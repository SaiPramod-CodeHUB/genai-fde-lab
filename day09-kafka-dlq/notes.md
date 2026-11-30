# Day 9 — Kafka refresh, Day B: poison messages, DLQ, ordering keys, schema evolution

Phase 1, Day 9. Runs in the `day08-kafka/` folder on your Mac — same broker,
same `payments` topic. This file was assembled Nov 30, 2026 from the Day 9
check-ins delivered Wed Nov 18 and Fri Nov 20 (Day 9 never had its own folder;
its lab always lived inside day08's broker). In the Dec 1 restart, this lab's
proof folds into **Wed Dec 2** (Restart Day 2, alongside the Day 7 proof and
the Kafka Day A run).

## Why these four topics, in one line each

- **Poison message + DLQ:** one bad record must never stall a partition
  forever; quarantine it, keep the good records flowing.
- **Ordering keys:** Kafka orders records inside one partition only — the
  key you choose IS your ordering guarantee.
- **Schema evolution:** producers and consumers upgrade at different times;
  only additive, compatible changes are safe.
- **The design frame:** retry the transient, quarantine the poison, alert on
  DLQ depth, and always keep a replay path.

## Command sequence (run from `day08-kafka/` on your Mac)

All broker commands run inside the container, same as Day A.

### 1. Broker state check

```bash
docker compose ps
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
```

Checkpoint: `kafka-day08` is Up (if not: `docker compose up -d`, wait ~20 s)
and `payments` is listed. If `payments` is gone (the broker was wiped), recreate
it — `--create --topic payments --partitions 3 --replication-factor 1` — and
re-produce Day A's 6 keyed messages (day08 notes.md, Step 3). Do not assume
the topic survived.

### 2. Create the DLQ topic

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
  --create --topic payments-dlq --partitions 3 --replication-factor 1
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
  --describe --topic payments-dlq
```

Checkpoint: `payments-dlq` shows partitions 0, 1, 2, each Leader 1,
Replicas 1, Isr 1.

### 3. Produce 3 good records + 1 poison

```bash
printf 'card-ok:{"type":"CARD","amount":300}\nupi-ok:{"type":"UPI","amount":30}\ncash-ok:{"type":"CASH","amount":3}\ncard-bad:{not json\n' \
  | docker exec -i kafka-day08 /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic payments \
    --property parse.key=true --property key.separator=:
```

Checkpoint: producer exits clean; `--describe --topic payments` end offsets
have grown by exactly 4. `card-bad:{not json` is the poison — it is not valid
JSON, so any consumer that parses the payload fails on it every time.

### 4. Meet the poison

```bash
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments --group g-dlq-demo \
  --property print.key=true --property print.partition=true \
  --property key.separator=: --max-messages 4
```

Checkpoint: 4 records print; point at `card-bad` and say why a naive
processing loop dies on it — it fails the same record on every poll, never
commits the offset past it, and the partition stalls behind it while the
records after it wait. One bad record becomes a full stop.

### 5. Quarantine: the poison goes to the DLQ, the topic keeps flowing

```bash
printf 'card-bad:{not json\n' \
  | docker exec -i kafka-day08 /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic payments-dlq \
    --property parse.key=true --property key.separator=: \
    --producer-property acks=all
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments-dlq --from-beginning \
  --property print.key=true --property key.separator=: --max-messages 1
```

Checkpoint: the DLQ holds exactly 1 record — the same key, the same payload.
`payments` still holds all 4 of its records. That is the whole idea:
quarantine, not deletion. The bad record is preserved for inspection and
replay; the good records were never blocked by it. (In code — Day 10's lab —
Spring Kafka does this automatically: retry, then publish to the DLT and
commit past the poison.)

### 6. Ordering keys proof

```bash
printf 'card-7:{"type":"CARD","amount":100}\ncard-7:{"type":"CARD","amount":200}\ncard-7:{"type":"CARD","amount":300}\n' \
  | docker exec -i kafka-day08 /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 --topic payments \
    --property parse.key=true --property key.separator=:
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments --from-beginning \
  --property print.key=true --property print.partition=true \
  --property key.separator=: 
```

Checkpoint: all three `card-7` records sit on ONE partition, in the order
100, 200, 300. Same key → same partition → order guaranteed for that key
only. The trap: if the same customer's payments went out under three
different keys, they could land on three partitions and be processed out of
order. One sentence to keep: **the key must be the business entity** (the
customer, the order, the PR) — never a random id, never null.

### 7. Schema evolution — own words, 4 rules (write them in this file)

a) **Additive only.** Adding a field WITH a default is safe (e.g. add
   `currency` defaulting to `"INR"`); old consumers ignore it, new consumers
   read the default on old records.
b) **Never rename or retype.** `amount` → `value`, or amount number → string,
   breaks every consumer still reading the old shape.
c) **Backward compatible** = an OLD consumer can read a NEW producer's
   records (the new schema must not require anything the old code lacks).
d) **Forward compatible** = a NEW consumer can read an OLD producer's
   records (the new code must tolerate fields that are absent).

### 8. DLQ design paragraph — own words (write it in this file)

Shape to cover, with the diagram:

```
producer ──► partition ──► consumer ──► process OK ──► commit
                              │
                              └──► fails ──► retry N times (backoff)
                                                │
                                                └──► still failing ──► DLQ
                                                                          │
                                          alert on DLQ depth ◄────────────┤
                                          replay after fix, or a human ───┘
                                          decides record by record
```

- Retry **transient** failures (downstream down, timeout) with backoff.
- Quarantine **poison** records (they will fail forever) after N attempts.
- DLQ depth is an **alert**, not a trash can — a growing DLQ means something
  upstream broke.
- Every DLQ record needs a **replay path** or a manual decision. A DLQ
  nobody reads is just a slower way to lose data.

## Close

Leave the broker UP — do NOT `docker compose down -v` tonight; Day 10's
Spring Kafka lab builds on this broker.

```bash
git add day08-kafka/notes.md
git commit -m "Day 9: Kafka DLQ + ordering + schema evolution"
git push
```

## Interview defence lines (say them aloud once)

1. "A poison message fails on every poll and blocks its partition; the fix
   is bounded retries, then a dead-letter topic, and the consumer commits
   past it — quarantine, never deletion."
2. "Ordering in Kafka is per-partition, so the key is the guarantee: key on
   the business entity and that entity's events stay in order."
3. "Schema changes are additive with defaults; rename or retype and you
   break consumers you don't control."
4. "This is the design half of my Apple work — the code half is Day 10's
   dedupe lab: at-least-once delivery plus idempotent consumption keyed on
   the business ID."
