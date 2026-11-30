# Day 5 — Spring Boot 3 internals: JPA / Hibernate (Fri Nov 13, 2026)

## Run it (on your Mac — the normal path)
```
cd ~/workspace/genai-fde-lab/day05-jpa
mvn spring-boot:run
```
Then in a second terminal (one curl at a time — pasting a block with
`# expect` comments makes curl try to fetch the comments, Day 4's noise):
```
curl localhost:8080/actuator/health
curl localhost:8080/payments
curl localhost:8080/payments/fees-by-type
curl localhost:8080/customers
curl localhost:8080/customers/eager
curl -X POST localhost:8080/payments -H 'Content-Type: application/json' \
  -d '{"type":"UPI","amount":200,"international":false,"customerId":1}'
curl -X POST localhost:8080/payments/batch-fail
curl localhost:8080/payments
```
Stop the app with Ctrl+C. End-of-day commit (your standing habit):
`git status` → `git add .` → `git commit -m "Day 5: JPA Hibernate"` → `git push`.

## Checkpoints (verified in this workspace, Nov 13 — Java 21.0.13, Spring Boot 3.2.5)
- App starts: `Started Day05Application in 11.528 seconds`.
- `/actuator/health` → `{"status":"UP"}` with `db` (H2, `isValid()`) + diskSpace + ping.
- `/payments` → 8 rows, the Day 3 dataset, fees exact: CARD 100→2.0, 250→5.0,
  400→8.0, 500 intl→15.0, 1000 intl→30.0; UPI 60→0.6, 90→0.9; CASH 30→0.0.
- `/payments/fees-by-type` → `{"CASH":0.0,"UPI":1.5,"CARD":60.0}` — identical
  to Day 3's in-memory Streams totals. Same maths, new source (the database).
- `/customers` → Asha 3 payments / 410.0, Ravi 3 / 930.0, Meera 2 / 1090.0.
- `/customers/eager` → the same three rows, same numbers.
- **N+1, visible in the SQL log** (`spring.jpa.show-sql=true`): `/customers`
  runs **4 SELECTs** — 1 for the customers + 1 per customer for its payments
  (`... from payment ... where customer_id=?`, three times). `/customers/eager`
  runs **1 SELECT** (`select distinct ... from customer ... left join fetch`).
  Same result, 4 queries vs 1 — that is the whole lesson.
- `POST /payments` (UPI 200, customer 1) → `{"id":9,...,"fee":2.0}`, count 8→9.
- `POST /payments/batch-fail` → HTTP 500, and the count **stays 9**: the two
  saves inside `createTwoThenFail()` were rolled back with the exception.
- `POST /payments` with `customerId: 99` → HTTP 400 (no such customer).

## The mechanism, in one paragraph (reference — your own-words version is the check)
JPA maps a class to a table (`@Entity`, `@Id`, `@GeneratedValue`) and a
repository interface (`JpaRepository`) to the SQL — Spring Data writes the
queries from method names (`findByType`) or from `@Query`. Associations are
loaded LAZY by default on the collection side (`@OneToMany`), so the
payments of a customer are fetched only when code touches them — one SELECT
per customer, the N+1 problem. The fix is a fetch plan, not EAGER on the
mapping: a JOIN FETCH (`@Query("select distinct c ... left join fetch
c.payments")`) loads parent + children in one SELECT, only for the query
that needs it. `@Transactional` draws the boundary: everything inside one
service method commits together, and a RuntimeException rolls it all back
(checked exceptions do not, by default). Returning entities from a
controller is the trap that ties it together — Jackson would touch lazy
fields after the session closes (`LazyInitializationException`), so the
controller returns DTO records instead.

## Root-cause stories from building this lab — two real ones
1. **`@EntityGraph` does not supply a query.** The first version put
   `@EntityGraph(attributePaths = "payments")` on a custom method
   `findAllWithPayments()` — and the app failed at startup:
   `No property 'findAllWithPayments' found for type 'Customer'`.
   Why: `@EntityGraph` only changes HOW a query fetches; Spring Data still
   derives the query from the method name, and there is no such property.
   Fix: an explicit `@Query` with `left join fetch` (plus `distinct`,
   because the join multiplies customer rows). Lesson: fetch plan ≠ query.
2. **Seeded ids break the identity sequence.** The first `data.sql` set
   explicit ids 1..8 — and the first `POST /payments` died with a PK
   violation on id 2. Why: H2's identity sequence never moved (the inserts
   bypassed it), so Hibernate's next generated id collided with a seeded
   row. Fix: `data.sql` omits ids entirely; the sequence assigns 1..8 in
   insertion order. Lesson: if you hand-write seed ids, you must also
   restart the sequence — or don't hand-write them.

## Line-by-line walkthrough
- `pom.xml` — parent `spring-boot-starter-parent:3.2.5` (versions + `-parameters`,
  as Day 4). `spring-boot-starter-web` = the HTTP layer. `spring-boot-starter-data-jpa`
  = Spring Data JPA + Hibernate + the transaction manager. `h2` (runtime) = the
  in-memory database — no server, schema from the entities, gone when the app stops.
  `spring-boot-starter-actuator` = `/actuator/health`. Alternative: PostgreSQL via
  Testcontainers or a local RDS — same entities, different datasource URL; H2 was
  chosen so the lab runs with zero setup.
- `Payment.java` — `@Entity` + `@Table("payment")`. `@Id @GeneratedValue(IDENTITY)`
  = the database assigns the id. `fee` is deliberately NOT a column: it is derived
  by `PaymentService.fee()` from type/amount/international (the Day 3 formula) —
  derived values go stale if stored. `@ManyToOne(fetch = LAZY)` = loading a payment
  does not drag its customer along. Protected no-arg constructor: JPA needs it,
  application code should not use it.
- `Customer.java` — `@OneToMany(mappedBy = "customer", fetch = LAZY)` = the N+1
  collection. LAZY is the default here and the correct one: EAGER on a collection
  would load every customer's payments on every customer query, even when the
  caller only wants names.
- `PaymentRepository.java` — `findByType` is a derived query: the name IS the query.
  Alternative: `@Query("select p from Payment p where p.type = :type")` — same result,
  explicit; derived names win while they stay readable.
- `CustomerRepository.java` — `findAllWithPayments()` with an explicit fetch-join
  `@Query` (see root-cause story 1). `distinct` because the join repeats the customer
  once per payment.
- `PaymentService.java` — the fee maths (Day 3 formula, unchanged), the two customer
  listings (lazy = N+1 demo, eager = fix), `@Transactional` create, and
  `createTwoThenFail()` — the rollback proof. Transactions sit on service methods,
  never on controllers: the boundary belongs to the business operation.
- `PaymentController.java` — thin: HTTP ↔ service, entities → DTO records. It never
  returns an entity, so Jackson never touches a lazy field outside a transaction.
  `POST /payments/batch-fail` intentionally returns the 500 — the point is the
  database count afterwards, not the status code.
- `application.properties` — H2 in-memory URL; `ddl-auto=create-drop` (fresh schema
  every start — lab only, never production); `show-sql=true` + `format_sql` so the
  N+1 is visible; `defer-datasource-initialization=true` so `data.sql` runs AFTER
  Hibernate creates the tables (without it: "table not found").
- `data.sql` — the Day 3 dataset as rows (see root-cause story 2 for why ids are omitted).

## Verification honesty note
Verified in this workspace by compiling with `javac -parameters` and running
the app with the exact jars Maven resolves for this pom (70 jars, Spring Boot
3.2.5 / Hibernate 6.4.4 / H2 2.2.224 — resolved with the workspace's Maven
resolver script, which fetches through the egress proxy; 7 jars were fetched
that way). NOT verified with `mvn` here — this workspace's Maven cannot reach
Maven Central directly. Your Mac runs Maven normally, so `mvn spring-boot:run`
is still the path. Two bugs were found and fixed by this verification (the
`@EntityGraph` startup failure and the seed-id PK collision) — both are
documented above as root-cause stories, and the delivered code is the fixed
version. Note for the record: dumping every jar in `~/.m2` onto one classpath
does NOT work (conflicting SLF4J versions kill startup) — the resolved
70-jar classpath is what runs.

## What is still yours to do today (not done for you)
- Run it on your Mac; in the SQL log, count the SELECTs for `/customers`
  (expect 4) vs `/customers/eager` (expect 1) and report both counts.
- Say in your own words: why LAZY is the right default for a collection,
  and why the fix is a fetch join on one query rather than EAGER on the mapping.
- Day 2 virtual-threads topics hit their +3 review today (Nov 13) — they ride
  in Block 2, see the Day 5 plan in chat.
- Tonight 8:41 PM: Day 5 evening quiz — JPA/Hibernate from this build + reviews.
