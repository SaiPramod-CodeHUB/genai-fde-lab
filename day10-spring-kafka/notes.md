# Day 10 — Spring Kafka dedupe lab: your Apple duplicate-message story, in code

Phase 1, Day 10 (two-day lag from the Nov 18–19 pause). This is the lab
version of your real Apple RCA story: a consumer processes a payment, crashes
before committing the offset, the message is redelivered, and the payment is
processed twice — unless the consumer dedupes on the business record ID.

## The story this lab proves (Section A vs Section B)

- **Section A — what you did at Apple:** Kafka at 50K+ msgs/day, a consumer
  that crashed after processing and before committing, the duplicate that
  followed, and the fix — idempotent consumption keyed on the business
  record ID, manual commits only after success, DLQ for poison.
- **Section B — what this lab is:** the same failure, reproduced on purpose
  in Spring Kafka, with the duplicate visible as a number (7 rows instead
  of 6, 2500.00 instead of 2000.00) and then fixed by the same dedupe. After
  today you can say "I reproduced it and fixed it in a lab" — the code is
  the evidence; the Apple part stays the production story, the lab is the
  proof you can still show the mechanism.

## Setup choices: what, why, why not the alternative

- **One Spring Boot app, three modes** (`--app.mode=produce | consume |
  report`). One jar, no separate producer/consumer projects — the lab is
  about the consumer's exactly-once *effect*, not about project layout.
- **Topic `payments-dedupe`, 1 partition.** The lab needs a deterministic
  read order so the crash point is predictable. In production you partition
  by key for scale and accept that order is per-partition only (Day 8).
- **H2 file DB (`./data/dedupe`), not in-memory.** The ledger must outlive
  the consumer process — the crash proof is meaningless if the dedupe
  store dies with the JVM. In production the dedupe store is the same
  transactional database as the business write, or a shared store every
  consumer can see. A per-process in-memory set loses dedupe state exactly
  when redelivery happens: on restart.
- **Dedupe by PRIMARY KEY insert, not check-then-insert.** The consumer
  attempts the INSERT and treats a duplicate-key failure as "already seen".
  That is atomic in the database. Check-then-insert in application code
  races when two consumers (or two threads) process the same redelivery
  at the same time.
- **Manual ack AFTER the write (`MANUAL_IMMEDIATE`).** The offset commits
  only after the ledger row is written. Without it, the crash-before-commit
  in Proof A would not be reproducible — the offset might already have
  been committed by the time of the crash.
- **Poison -> DLQ via `DefaultErrorHandler`** (2 retries at 1 s, then
  `DeadLetterPublishingRecoverer` to `payments-dedupe-dlt`). The Day 9
  poison stall, now in code: retrying forever in place is what stalls the
  partition.
- **Producer: acks=all + idempotence.** Kills producer-side retry
  duplicates only (Day 8). It does not stop consumer redelivery — that is
  this lab's whole point.

## The six payments (fixed order, single partition)

| # | paymentId | type | amount | fee |
|---|-----------|------|--------|-----|
| 1 | card-1 | CARD intl | 1000 | 2.90 |
| 2 | card-2 | CARD domestic | 500 | 1.50 |
| 3 | upi-1 | UPI | 200 | 0 |
| 4 | upi-2 | UPI | 150 | 0 |
| 5 | cash-1 | CASH | 100 | 0.50 |
| 6 | cash-2 | CASH | 50 | 0.50 |

Totals for six: amount **2000.00**, fee **5.40**.

## Steps (run from `day10-spring-kafka/` on your Mac, unless stated)

### Step 1 — Broker check (day08-kafka)

```bash
cd ~/workspace/genai-fde-lab/day08-kafka
docker compose ps
docker exec kafka-day08 /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
```

Checkpoint: `kafka-day08` is Up and the topic list returns (it may show
only `payments` — `payments-dedupe` is created by the app on first start).
If the broker is down: `docker compose up -d`, wait ~20 s, re-run. If Day 9
ended with `docker compose down -v`, the Day 9 topics are gone — fine, Day 10
uses its own topic.

### Step 2 — Build + unit tests (no broker needed)

```bash
cd ~/workspace/genai-fde-lab/day10-spring-kafka
mvn clean package
```

Checkpoint: `BUILD SUCCESS`, **7 tests, 0 failures** — FeeServiceTest (4),
LedgerServiceTest (2: dedupe skips the second delivery, naive double-counts),
PaymentEventJsonTest (1). The tests prove the dedupe mechanism without a
broker; the live Kafka proof is the steps below.

### Step 3 — Produce the six payments

```bash
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=produce --app.listener.enabled=false
```

Checkpoint: 6 `SENT` lines (card-1 … cash-2), then `PRODUCE DONE`, exit 0.
The jar exits by itself — no Ctrl-C.

### Step 4 — Proof A, run 1: naive consumer, simulated crash

```bash
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=consume \
  --app.group=g-naive --app.dedupe=false --app.crash-after=2
```

Checkpoint: exactly 2 `PROCESSED(naive)` lines (card-1, card-2), then
`SIMULATED CRASH after 2 messages — exiting WITHOUT acking card-2`, exit
code 1. card-2 is in the ledger, but its offset was never committed.

### Step 5 — Proof A, run 2: restart, same group, no crash flag

```bash
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=consume \
  --app.group=g-naive --app.dedupe=false --app.crash-after=0
```

Checkpoint: 5 `PROCESSED(naive)` lines — **card-2 first, again**, then
upi-1, upi-2, cash-1, cash-2 — then `IDLE 10 s` and a clean exit. The
redelivery is visible in the log before it is visible in the numbers.

### Step 6 — Report A: the duplicate as a number

```bash
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=report --app.listener.enabled=false
```

Checkpoint:
```
naive  : rows=7 amount=2500.00 fee=6.90
deduped: rows=0 amount=0 fee=0
```
7 rows, not 6. The 7th row is card-2, processed twice because the offset
was committed after the write and the crash landed between them. Write
that sentence down — it is the Apple story in one line.

### Step 7 — Proof B: same crash, dedupe on (fresh H2, fresh group)

```bash
rm -rf data
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=produce --app.listener.enabled=false
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=consume \
  --app.group=g-dedupe --app.dedupe=true --app.crash-after=2
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=consume \
  --app.group=g-dedupe --app.dedupe=true --app.crash-after=0
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=report --app.listener.enabled=false
```

Checkpoint: run 1 shows `PROCESSED card-1, card-2` then the crash line.
Run 2 shows **`DUPLICATE-SKIPPED card-2`**, then PROCESSED upi-1 … cash-2.
Report:
```
naive  : rows=0 amount=0 fee=0
deduped: rows=6 amount=2000.00 fee=5.40
```
Same crash, same redelivery, 6 rows. The dedupe store — not the offset —
is what made the reprocess a no-op.

### Step 8 — Poison to the DLQ (fresh H2, fresh group)

```bash
rm -rf data
printf 'bad-1:{not json' | docker exec -i kafka-day08 /opt/kafka/bin/kafka-console-producer.sh \
  --bootstrap-server localhost:9092 --topic payments-dedupe \
  --property parse.key=true --property key.separator=:
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=consume \
  --app.group=g-poison --app.dedupe=true --app.crash-after=0
docker exec kafka-day08 /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic payments-dedupe-dlt --from-beginning --max-messages 1
```

Checkpoint: the consumer logs 6 PROCESSED, then 6 DUPLICATE-SKIPPED (the
second copy of the six, produced in Step 7), then the poison fails and is
retried — and the DLT consumer prints exactly 1 message: `{not json`.
The partition never stalled: the poison was quarantined after 3 attempts
and the consumer moved on. Report after this step still reads
`deduped: rows=6 amount=2000.00 fee=5.40`.

### Step 9 — Stretch, if time: the double-send (webhook-retry analogue)

```bash
rm -rf data
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=produce --app.listener.enabled=false --app.send-twice=true
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=consume \
  --app.group=g-twice --app.dedupe=true --app.crash-after=0
java -jar target/day10-spring-kafka-1.0-SNAPSHOT.jar --app.mode=report --app.listener.enabled=false
```

Checkpoint: 12 records on the topic, 6 PROCESSED + 6 DUPLICATE-SKIPPED,
report `deduped: rows=6 amount=2000.00 fee=5.40`. This is the Project 1
shape: a GitHub webhook delivered twice, reviewed once.

### Step 10 — Day close

Write the own-words paragraph below in this file, then:

```bash
git status
git add day10-spring-kafka
git commit -m "Day 10: Spring Kafka dedupe lab — crash-before-commit repro + DLQ"
git push
```

Checkpoint: `git status` clean after the push; report the commit hash.

## Theory anchors (Block 2)

- **At-least-once is the default honest contract.** A consumer that
  processes and then commits can always crash between the two. The broker
  cannot know the processing happened, so it redelivers. Exactly-once
  *delivery* does not exist; exactly-once *effect* is what you build —
  with dedupe on a business key, or with transactions.
- **The offset is a progress marker, not a record of what was processed.**
  Committing it says "I am done up to here". The dedupe store is the
  record of what was processed. That is why the dedupe store must be
  durable and shared, and why the offset alone can never make a reprocess
  safe.
- **Idempotent producer vs idempotent consumer — different duplicates.**
  The producer's idempotence kills the retry duplicate (same send, retried
  by the producer). The consumer's dedupe kills the redelivery duplicate
  (same record, delivered twice because the offset was not committed).
  Both are needed; neither replaces the other.
- **Why the primary key, not a SELECT first.** `SELECT …; if absent,
  INSERT` has a race: two consumers can both see "absent" and both insert.
  The unique constraint makes the database the arbiter — one insert wins,
  the other fails, atomically.
- **Manual ack placement is the whole design.** Ack *after* the write:
  crash → redelivery → dedupe catches it. Ack *before* the write: crash →
  message lost forever. Auto-commit on a timer: crash → either of the
  above, depending on timing — which is why "it worked in testing" is not
  an answer.

## Diagram — the duplicate, drawn from memory

```
producer (acks=all, idempotent)
        │  6 payments, key = paymentId
        ▼
topic payments-dedupe (1 partition)
        │
        ▼
consumer (group g-naive / g-dedupe)
        │
        ├──► write ledger row ──► ack offset ──► next message
        │
        └──► CRASH between write and ack
                  │
                  ▼
             offset NOT committed
                  │
                  ▼
             restart ──► SAME message redelivered
                  │
        ┌─────────┴──────────────────────┐
        ▼                                ▼
  naive: 2nd row written          dedupe: PK insert fails
  rows=7, amount=2500.00          DUPLICATE-SKIPPED, ack anyway
                                  rows=6, amount=2000.00

poison message: parse fails ──► retry x2 ──► payments-dedupe-dlt
                (partition never stalls; poison kept for inspection)
```

## Own-words paragraph (Block 2 — write it here)

> (Your paragraph: at-least-once means ___; the offset is ___ and the
> dedupe store is ___; the crash in Proof A duplicated card-2 because ___;
> the primary-key insert beats check-then-insert because ___; in production
> the dedupe store must live ___ because ___.)

## RCA table

| # | Symptom | Root cause | Fix | Proof |
|---|---------|-----------|-----|-------|
| 1 | 7 rows, amount 2500.00 after a crash | Offset committed only after the write; crash landed between write and ack, so card-2 was redelivered and re-processed | Dedupe on business id (paymentId PK) — redelivery becomes a no-op | Proof B report: 6 rows, 2000.00, 5.40 |
| 2 | Duplicate counted even though the producer is idempotent | Producer idempotence kills producer-side retry dupes only; it cannot stop consumer redelivery | Consumer-side dedupe (this lab) — the two mechanisms cover different duplicates | Proof A vs B: same producer, different consumer |
| 3 | Poison message would stall the partition | A message that fails every time is retried in place forever | DefaultErrorHandler: 2 retries, then DLQ + commit past it | Step 8: DLT holds `{not json`, consumer advanced |
| 4 | (Design) check-then-insert race | Two consumers can both see "absent" and both insert | PK-insert-catch: the database arbitrates atomically | LedgerServiceTest: second delivery returns false |

## Defence drill (Block 3 — answer aloud, from memory)

1. "Your consumer crashed after processing a payment. Walk me through
   exactly what happens on restart — and what breaks if you ack before
   the write."
2. "Why dedupe on the business record ID and not on the offset?"
3. "Your producer is idempotent. Why can a payment still be processed
   twice?"
4. "Two consumers process the same redelivery at the same time. Why does
   check-then-insert fail, and what does the primary key change?"
5. "Where does the dedupe store live in production, and what breaks if it
   is a per-process in-memory set?"

## Honest limits

- VM-verified: `mvn clean package` compiles and the 7 unit tests pass
  (no broker on this VM), and `report` mode runs end to end — context
  wires up, `schema.sql` creates both ledgers, report prints
  `naive: rows=0 / deduped: rows=0` on a fresh DB. The live Kafka proofs
  (Steps 3–9) run on your Mac against the Day 8 broker — the checkpoints
  above are the expected values, not a confirmed run.
- If the broker is down when the app starts, startup logs
  `KafkaAdmin: Could not configure topics` (Timed out waiting for a node
  assignment) and continues — that error is non-fatal. The real signal is
  the produce/consume step failing; go back to Step 1 and start the broker.
- The H2 file is a single-process store: it proves the mechanism. A
  production dedupe store is the same transactional DB as the business
  write (one transaction: business row + dedupe record) or a shared store.
- This lab does not cover Kafka transactions (`read_committed` +
  transactional producer) — that is the exactly-once-delivery variant,
  and its cost (throughput, latency, operational complexity) is a Phase 3
  Flink-block topic.

## Dec 3 Mac run — the crash gap cuts both ways (verified RCA)

First Proof A run on the Mac did NOT match the checkpoint: report read
`naive: rows=5 amount=1000.00 fee=2.50` instead of `7 / 2500.00 / 6.90`.
Row arithmetic identifies the set exactly: card-2 + upi-1 + upi-2 + cash-1 +
cash-2. card-1 missing, card-2 present once — a LOSS, not a duplicate.

Root cause: the ack and the write are not atomic, and the simulated crash
(`Runtime.halt(1)`) killed BOTH sides of the gap. card-1's offset commit
(MANUAL_IMMEDIATE) lives in Kafka and survived; its ledger insert was still
in H2's in-memory write buffer and evaporated with the JVM. card-2's insert
evaporated too, but its offset was never committed, so it was redelivered
and written once in run 2. On the VM verification run the writes happened
to flush before the halt (7 rows); on the faster Mac they did not (5 rows).
Timing, not logic — and timing is not a proof.

Fix: `LedgerService.flush()` runs H2 `CHECKPOINT`, called in the crash
branch immediately before `halt(1)`, so the simulated crash isolates the
one variable under test — the missing ack. Re-run after the fix:
`naive: rows=7 amount=2500.00 fee=6.90` — checkpoint exact.

The interview-grade sentence: "At-least-once is a promise about delivery,
not about your database. The offset commit and the business write are two
systems; a crash between them gives you a duplicate if the write landed
first, and a loss if the commit landed first. Dedupe on a business key
closes the duplicate side; nothing closes the loss side except making the
write at least as durable as the commit."

## Dec 3 Mac run — the .DLT naming trap (verified RCA)

Step 8's first check read `payments-dedupe-dlt` as EMPTY (0 messages),
while the report still read `deduped: rows=6 amount=2000.00 fee=5.40` and
the main topic held all 19 records (18 good + the poison). Diagnosis path:
count the topic (19 — the poison landed), then check the topic the
framework actually writes to. `payments-dedupe.DLT` held exactly 1 message:
`{not json`. The error handler had worked perfectly — retries, publish,
commit past the poison, partition never stalled.

Root cause: `DeadLetterPublishingRecoverer` was constructed with no
destination resolver, so it used Spring Kafka's DEFAULT dead-letter name
(original topic + ".DLT"), while the lab declared and verified
`payments-dedupe-dlt`. Two names, one letter apart in spirit, different
topics in fact.

Fix: the recoverer now takes an explicit destination resolver to
`payments-dedupe-dlt` (see DedupeConfig). The interview-grade sentence:
"Never inherit a framework default you haven't read — especially a name.
The system was working; my map of it was wrong, and I verified against the
broker instead of arguing with it."
