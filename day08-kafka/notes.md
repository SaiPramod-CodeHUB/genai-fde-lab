# Day 8 — Kafka refresh, Day A: mechanics

Phase 1, Day 8 (one-day lag from the weekend burn-down). No Java app today:
the mechanics are learned through the broker's own CLI tools. Day B adds the
Spring Kafka lab that reproduces your Apple duplicate-message story.

## Setup choices: what, why, why not the alternative

- **KRaft mode, not Zookeeper.** Zookeeper was removed in Kafka 4.0; the
  broker now stores its own metadata (the controller quorum). Learning the
  Zookeeper layout would be learning a dead topology.
- **One broker, not three.** This day is about partitions, offsets, groups and
  acks — all visible on one broker. Three brokers prove replication and
  leader election; that is a different day, and a single broker keeps the
  failure surface to zero while the concepts land.
- **Console tools, not a Java producer/consumer.** `kafka-console-producer`
  and `kafka-console-consumer` expose exactly the knobs Day A is about
  (acks, idempotence, group id, auto-commit). A Java app would hide them
  behind Spring defaults. Day B is the code day.
- **Topic `payments`, 3 partitions, replication factor 1.** Three partitions
  is the smallest number that makes group splits and key-to-partition
  mapping visible. RF 1 because there is only one broker to replicate to.

## Command sequence (run from `day08-kafka/` on your Mac)

All broker commands run inside the container; `localhost:9092` works from
inside because the broker listens on 9092.

### 1. Start the broker

```bash
docker compose up -d
docker compose logs kafka | tail -5
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
```

Checkpoint: the logs show the broker started; `--list` returns empty with
exit 0 (no error, no topics yet). First run pulls the `apache/kafka:3.9.0`
image (~500 MB) — if the pull is slow, that is the only slow part; the
rest of the day is instant.

### 2. Create the topic

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
  --create --topic payments --partitions 3 --replication-factor 1
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
  --describe --topic payments
```

Checkpoint: `payments` exists with partitions 0, 1, 2; each shows Leader 1,
Replicas 1, Isr 1. (Isr = in-sync replicas — the only replica here.)

### 3. Produce 6 keyed messages

```bash
printf 'card-1:{"type":"CARD","amount":1000}\ncard-2:{"type":"CARD","amount":500}\nupi-1:{"type":"UPI","amount":200}\nupi-2:{"type":"UPI","amount":150}\ncash-1:{"type":"CASH","amount":100}\ncash-2:{"type":"CASH","amount":50}\n' \
  | docker exec -i kafka-day08 /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic payments \
    --property parse.key=true --property key.separator=:
```

Checkpoint: the producer exits with no error. Re-run `--describe --topic
payments`: the three partitions' log-end offsets now sum to 6. The split
across partitions is decided by the key hash — do not expect an even 2/2/2.

### 4. Consume from the beginning, with key and partition shown

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments --from-beginning \
  --property print.key=true --property print.partition=true \
  --property key.separator=: --max-messages 6
```

Checkpoint: exactly 6 lines, each showing its partition and key. Same key
always lands on the same partition — that is the whole ordering guarantee:
**order is per partition, never across partitions.** A consumer that needs
global order is asking for something Kafka does not give.

### 5. Consumer groups + a live rebalance (two terminals)

Terminal A — consumer 1, group `g-demo` (waits for new messages):

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments --group g-demo
```

Terminal B — consumer 2, same group `g-demo`, same command. Then in a
third terminal, produce 6 more messages (same `printf` pipe as step 3, new
keys `card-3` … `cash-4`, or the same keys again — same key, same partition):

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-consumer-groups.sh \
  --bootstrap-server localhost:9092 --describe --group g-demo
```

Checkpoint: both consumers print a share of the 6, and `--describe` shows
two different CONSUMER-IDs splitting partitions 0, 1, 2 (one member holds
two partitions, the other holds one). Now kill consumer 2 (Ctrl-C in
terminal B), produce 3 more messages, and describe again.

Checkpoint: consumer 1 alone prints all 3 new messages, and `--describe`
shows one member holding all three partitions. That handover is a
**rebalance**: the group noticed a member left, revoked its partitions,
and reassigned them. Rebalances are why a consumer that takes too long
between polls gets its partitions taken away (`max.poll.interval.ms`).

### 6. Producer reliability: acks + idempotence

```bash
printf 'card-9:{"type":"CARD","amount":900}\nupi-9:{"type":"UPI","amount":90}\ncash-9:{"type":"CASH","amount":9}\n' \
  | docker exec -i kafka-day08 /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic payments \
    --property parse.key=true --property key.separator=: \
    --producer-property acks=all --producer-property enable.idempotence=true
```

Verify they landed (fresh group reads everything from the start):

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments --group g-verify \
  --from-beginning --max-messages 15
```

Checkpoint: 15 messages total (6 + 6 + 3). Write these two lines in your
own words below (Block 2):

- `acks=all` means the broker waits until **all in-sync replicas** have the
  record before telling the producer it succeeded. `acks=1` means the
  leader only; `acks=0` means the producer does not wait at all — fastest,
  and the first thing to lose on a broker crash.
- `enable.idempotence=true` gives the producer an id and a sequence number
  per partition; the broker drops a retried send with a sequence it has
  already seen. Idempotence kills **producer-side duplicates** (the retry
  duplicate). It does not stop a consumer from processing the same record
  twice — that is the consumer's job (dedupe on a key), which is Day B.

### 7. Delivery semantics: the redelivery proof

Same group, auto-commit **off** — offsets are never committed, so a restart
re-delivers everything:

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments --group g-nocommit \
  --from-beginning --consumer-property enable.auto.commit=false --max-messages 6
# run the exact same command again, same group
```

Checkpoint: the second run prints all 6 again. Nothing was committed, so
the broker has no record of progress — **at-least-once**. Now the same
pair of runs with the default (auto-commit on) in group `g-commit`.

Checkpoint: the second run prints nothing new. Offsets were committed, so
the broker knows where the group stopped — but if the consumer had crashed
*after* processing a message and *before* the commit, that message would
be processed twice. That is the honest trade: at-least-once + dedupe on a
business key is what real systems run; exactly-once needs transactions
(idempotent producer + `read_committed` consumer) and costs throughput.

## Theory anchors (Block 2)

- **Topic / partition / offset.** A topic is a log split into partitions;
  each partition is an append-only, ordered sequence; an offset is a
  message's position *within its partition*. There is no global offset.
- **Key → partition.** `murmur2(key) % partition-count`. Same key, same
  partition, same order. Change the partition count and the mapping moves —
  that is why partition count is a design decision, not a tuning knob.
- **Consumer group.** One group = one logical consumer; the broker splits
  the topic's partitions across the group's live members; a partition
  belongs to exactly one member at a time. Two groups on the same topic
  each get every message (pub/sub); one group shares the load (queue).
- **Offsets live in `__consumer_offsets`.** A group's progress is a
  committed offset per partition, stored by the broker — not by the
  consumer. `--describe` reads it.
- **Replication / ISR.** The leader takes writes; followers replicate;
  the ISR is the set of replicas caught up. `acks=all` + `min.insync.replicas`
  is the durability dial: lose the leader and the ISR still has your data.
- **Section A (your Apple work) vs Section B (design answers).** Section A:
  Kafka at 50K+ msgs/day, consumer groups, rebalancing you lived through,
  the duplicate-message RCA. Section B: everything above as design
  language — "I would set acks=all and dedupe on PR + commit SHA" is a
  design answer, and it is honest because Day B codes exactly that.

## Own-words paragraph (Block 2 — write it here)

> (Your paragraph: a partition is ___; a consumer group is ___; at-least-once
> means ___; the one line you would say in an interview about acks and
> idempotence is ___.)

## Stop the broker

```bash
docker compose down -v
```

Checkpoint: `docker ps` shows no `kafka-day08` container. The `-v` wipes
the broker's data — Day B starts from a clean slate on purpose.

## What Day B adds (tomorrow)

Poison messages + DLQs, schema evolution, ordering guarantees and
partitioning keys, and the Spring Kafka lab in Docker that reproduces your
duplicate-message scenario and fixes it with idempotent consumption keyed
on a business id — the lab version of your Apple RCA story.

## Diagrams — draw these from memory (added Nov 18, visual-learning pass)

### 1. Keys, partitions, and the consumer group

```
producer ──key = customerId──►  topic: payments
                                  ┌─────────────┐
                                  │ partition 0 │──► consumer A ┐
                                  │ partition 1 │──► consumer B ┤ group:
                                  │ partition 2 │──► consumer A ┘ payments-cg
                                  └─────────────┘
Same key ──► same partition ──► order guaranteed FOR THAT KEY ONLY.
There is no global order across partitions — say that before the
interviewer does.

Rebalance: a consumer joins or dies ──► partitions are re-dealt
among the survivors. During the rebalance, consumption pauses.
That pause is normal, not an error.
```

### 2. Delivery semantics — why duplicates happen and what eats them

```
producer ──► partition ──► consumer ──► process ──► commit offset
                                                 │
              crash / failure BEFORE commit ─────┘
                        │
                        ▼
              message is REDELIVERED (at-least-once)
                        │
                        ▼
              the SAME payment processed twice — unless:
                        │
        ┌───────────────┴────────────────┐
        ▼                                ▼
  idempotent consumer              poison message
  keyed on business record ID:     (fails every time):
  "seen this ID? skip it"          after N attempts ──► DLQ
                                   (Day B builds this)
```

### 3. acks in one picture

```
acks=0    fire and forget ──► fastest, can silently lose messages
acks=1    leader confirms ──► lost only if leader dies before copying
acks=all  leader + replicas confirm ──► slowest, the setting your
          Apple platform used, with idempotent consumers on top
```
