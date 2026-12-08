# Day 7 — Microservices project: payments, split four ways

One system, four Spring Boot services, built from the labs of Days 1–6:

```
client ──► gateway-service :8080 ──► auth-service :8081     (login → JWT)
                    │                payment-service :8082  (JPA, payments data)
                    │                       │
                    └──── no route ──► fee-service :8083    (fee rules; internal only)
                                          ▲
                          payment-service calls it directly over HTTP
```

| Service | Port | Owns | Talks to |
|---|---|---|---|
| gateway-service | 8080 | routes, edge JWT check | auth, payment (routing) |
| auth-service | 8081 | users, passwords, signing keys | nobody (issues tokens) |
| payment-service | 8082 | the payments database | fee-service (HTTP) |
| fee-service | 8083 | the fee rules | nobody (pure function) |

## One request, end to end

1. `POST :8080/auth/login {user / user123}` — the gateway's filter whitelists
   `/auth/**` (you cannot require a token to get a token) and routes it to
   auth-service, which checks the password against the BCrypt hash and returns
   a signed JWT (1-hour expiry).
2. `GET :8080/payments` with `Authorization: Bearer <token>` — the gateway
   verifies the signature at the edge (bad token dies here, 401, never routed),
   adds an `X-User` header, and routes to payment-service.
3. payment-service verifies the signature AGAIN (its own filter — see "why two
   checks" below), loads the payments from its database, and for each payment
   asks fee-service `POST :8083/fees/quote` for the fee, because the fee rule
   no longer lives in payment-service.
4. `GET :8080/payments/fees-by-type` groups those fees with `groupingBy` —
   the Day 3 stream, except every fee inside it is now an HTTP call. Expected:
   `{CARD=60.0, UPI=1.5, CASH=0.0}` — the same totals as Days 3 and 5. The rule
   didn't change; only its address did.

## Each service: what it does, why it exists, why not the alternative

The test for "should this be its own service?" used throughout: **does it
change, scale, or fail independently of the others?** If yes, a split can pay
for itself. If no, it's a distributed monolith — all of the costs, none of
the benefits.

### gateway-service — the front door
- **What:** Spring Cloud Gateway on 8080. Routes by path, verifies the JWT
  before routing, adds `X-User`. Holds no data and no business logic.
- **Why it exists:** one public address; one place for cross-cutting rules
  (today: the token check; later: rate limiting, logging, tracing headers);
  the internal topology (ports, service count) stays hidden and changeable.
- **Why not clients calling services directly?** Then every client hard-codes
  every service's address, every service re-implements edge concerns, and
  "internal" services like fee-service have no enforcement point for staying
  internal. The gateway's missing `/fees/**` route IS the enforcement:
  `POST :8080/fees/quote` with a valid token returns 404.
- **Cost to be able to name:** one extra hop on every request, and a
  component that must itself be highly available — if the gateway is down,
  everything is down.

### auth-service — identity, in exactly one place
- **What:** the only service with users, passwords (BCrypt), an
  `AuthenticationManager`, and the token-signing code. `POST /auth/login`
  in, JWT out. It never verifies tokens — nothing it serves needs one.
- **Why it exists:** credentials are the most sensitive data in the system;
  concentrating them in one small service shrinks the attack surface and
  means a password-rule change (hashing cost, lockout policy) ships in one
  place. It is also the only service that must be able to SIGN — see the
  shared-secret discussion under Security.
- **Why not a login endpoint inside payment-service (the Day 6 shape)?**
  Day 6's monolith did exactly that, and it was right for one deployable.
  The moment there are two services that need "who is calling?", duplicating
  the user store into both is how you get divergent passwords and double
  the credential exposure. Issue once, verify anywhere is the whole point
  of JWT.
- **Alternative worth naming in an interview:** don't build this at all —
  Keycloak / Okta / Entra ID exist precisely so a team doesn't hand-roll
  identity. Building it here is for understanding; adopting an IdP is the
  production default.

### payment-service — the data owner
- **What:** Day 5's JPA app as a service: `Customer`/`Payment` entities, H2,
  the N+1 pair (`/customers` = 4 SELECTs, `/customers/eager` = 1 via JOIN
  FETCH), the transactional rollback proof (`/payments/batch-fail`), and JWT
  verification on every endpoint. Fees come from fee-service via `FeeClient`.
- **Why it exists:** it owns the payments data, and the rule is **database
  per service** — no other service touches these tables; they ask over HTTP.
  That is what makes independent deployment real instead of theoretical.
- **Why JPA/Hibernate still matters here:** splitting the system changed
  nothing inside this service's database. The N+1 is still 4 SELECTs, the
  fix is still a fetch join, `@Transactional` still bounds at the service
  method. Most "microservices problems" in real systems are ordinary JPA
  problems wearing a network.
- **Its security is the mirror of auth-service's:** no users, no passwords,
  no `AuthenticationManager` — a filter that verifies signatures and builds
  the caller's authorities from the token's `roles` claim. It never calls
  auth-service per request; the signature is the trust.

### fee-service — one rule, independently deployable
- **What:** `POST /fees/quote {type, international, amount}` → `{fee}`.
  Stateless, no database, no security. Day 1's sealed `PaymentMethod`
  hierarchy picks the rate (CARD 2% domestic / 3% international, UPI 1%,
  CASH 0) with an exhaustive pattern-matching switch — no `default`, so a
  fourth payment method breaks the build until its rate is decided.
- **Why it exists:** fee rules are business policy that changes on a pricing
  team's schedule. Splitting it out means a rate change redeploys a tiny
  stateless service, not the app that owns the payments database.
- **Why not just a shared library (a jar both services depend on)?** Honest
  answer: for a rule this small, a library is a defensible — maybe better —
  choice: no network hop, no runtime dependency, versioned with the caller.
  The service costs a network call per fee and a new failure mode
  (fee-service down ⇒ payments API down). The service wins when the rule
  must change WITHOUT redeploying callers, or when callers in other
  languages need it. Being able to argue BOTH sides of this one is the
  interview skill; the split here is a teaching choice, made knowingly.
- **Why it has no security and no gateway route:** it is internal-only, and
  the gateway enforces that by not routing it. The trade-off to name: on a
  real network, "internal" must also mean network-level isolation (or mTLS /
  service tokens) — anyone who can reach port 8083 directly can ask for
  fees. Today that's acceptable (fees are not secret); the pattern is what
  matters.

## Java 8 / 11 / 17 features — where each one lives and why

| Feature | Since | Where in this project | Why there |
|---|---|---|---|
| Streams + `groupingBy`/`summingDouble` | 8 | `PaymentService.feesByType()` | Day 3's aggregation, now over DB rows + remote fees |
| `Optional.orElseThrow` | 8 | `PaymentService.create()` | `findById` absence becomes the 400 the controller promises |
| `java.time.Duration` | 8 | `AuthController` token TTL | Expiry as a duration, not magic milliseconds |
| Lambdas / method references | 8 | everywhere (`Payment::getType`, `this::fee`) | The stream pipelines read as the operations they are |
| `HttpClient` | 11 | `FeeClient` | The inter-service call with zero extra libraries; before Java 11 this needed HttpURLConnection or a dependency |
| `var` | 11 | `FeeClient` | Types obvious from the right-hand side aren't repeated |
| `String.isBlank()` | 11 | `PaymentMethod.from()` | Input validation without a regex or a utility class |
| Records | 17 | every DTO (`LoginRequest`, `QuoteRequest/Response`, `PaymentDto`, `CustomerDto`) | Immutable wire shapes with no boilerplate; Jackson binds by component name |
| Sealed classes | 17 | `PaymentMethod` in fee-service | The set of payment methods is closed — the compiler enforces it |
| Pattern matching for switch | 17 | `PaymentMethod.rateFor()` | Exhaustive over the sealed set, **no default** — a new method type is a compile error until priced |
| Text blocks | 17 (15+) | `FeeClient` JSON body | The request JSON written readably, not as one escaped string |
| Switch expressions | 14+ | `PaymentMethod.from()` | Open-set switch (any string can arrive) — this one HAS a default, which throws: closed set → no default; open set → default that rejects |

## Security model

- **HS256 (shared secret).** The same secret string sits in auth-service
  (signs), payment-service (verifies) and the gateway (verifies). HMAC is
  symmetric: whoever can verify can also mint. That is the known weakness —
  the production answer is asymmetric keys (RS256): auth keeps the private
  key, verifiers hold only a public key, usually fetched from a JWKS
  endpoint. The lab uses HS256 so the whole mechanism fits in your head and
  in one string you must keep identical in three places — if a Mac run 401s
  with a known-good token, a mismatched secret is suspect #1.
- **Why verify at the gateway AND in the service?** Different threat models.
  The gateway check keeps junk off the services and gives one edge policy.
  The service check exists because "the gateway already checked" is not a
  boundary: anyone who can reach port 8082 directly bypasses the gateway
  completely (your own curl in the run proves 8082 answers directly). A
  service that trusts the network instead of the signature is unprotected
  the day one port is exposed by mistake.
- **401 vs 403.** 401 = not authenticated (no token, bad signature, expired).
  403 = authenticated but not allowed. Getting 401 for the first case needs
  an explicit `HttpStatusEntryPoint` — without one, Spring Security's
  default entry point answers 403 for unauthenticated requests too. That
  was found live during verification (RCA story 1 below) and fixed in both
  this project and Day 6's lab.
- **Stateless trade-off.** No sessions anywhere: any instance can verify any
  request, so services scale horizontally with no shared session store.
  The price: no server-side revocation — a token for a deleted user works
  until it expires. Short lifetimes (1 hour here) are the mitigation;
  refresh-token + revocation-list designs are how real systems buy it back.
- **The signature proves origin, not secrecy.** A JWT payload is Base64,
  readable by anyone holding the token. Never put anything secret in a
  claim; the signature proves auth-service said it and nobody edited it —
  nothing more.

## Two root-cause stories from building this (both fixed)

**RCA 1 — every error came back 403.** First verification run: no-token
requests returned 403 (expected 401), and worse, any controller exception —
including the deliberate batch-fail — also surfaced as 403 with an empty
body, while `/customers` (no exception) returned 200 with the same token.
Diagnosis: two separate defaults stacking. (a) With no form-login or
HTTP-basic configured, Spring Security's default authentication entry point
is a 403 entry point, so "unauthenticated" and "forbidden" collapse into
one status. (b) When a controller throws, the servlet container re-dispatches
the request to `/error`; that ERROR dispatch passes through the security
chain again, matches `anyRequest().authenticated()`, and — because the JWT
filter is a `OncePerRequestFilter` that does not re-run on error dispatches —
the dispatch is denied: the real 500 is masked by a 403. Fix:
`HttpStatusEntryPoint(UNAUTHORIZED)` for (a) and
`dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()` for (b).
Lesson: in a secured API, a 403 with an empty body on an endpoint that
should 500 means "check the error dispatch before you check your code."
The same fix was applied to Day 6's `SecurityConfig`.

**RCA 2 — the orphan save.** First run of `POST /payments` saved the row,
then failed: the controller saved inside the transaction, and only
afterwards built the response DTO — which is where the fee call lived.
When the fee call failed, the client got an error for a payment that
existed. Fix: quote before you commit — the create flow now asks
fee-service FIRST (outside any transaction; if fee-service is down, nothing
is written), then saves. Two principles in one move: never hold a database
transaction open across a network call, and order side effects so the
fallible remote check precedes the local commit. Verified: with fee-service
unreachable, POST returns 500 and the payment count does not move.

## What this design costs (say these before the interviewer does)

- **Chattiness:** `GET /payments` makes one fee call per payment — 8 calls
  for 8 rows. Fixes: a batch quote endpoint, caching the (tiny, slow-changing)
  rate table, or the shared-library design argued above.
- **No resilience:** `FeeClient` has no timeout tuning, retry, or circuit
  breaker — fee-service down = payments down. That is exactly Phase 2's
  Resilience4j day, applied to this very call.
- **No service discovery:** addresses are hard-coded (`localhost:8081` etc.).
  Real deployments use discovery (Kubernetes DNS, Eureka/Consul) or a
  platform's service registry; the gateway routes and `fee.service.url`
  would point at names, not ports.
- **Distributed transactions don't exist here:** `@Transactional` covers
  payment-service's database only. It cannot roll back anything in another
  service. Cross-service consistency = saga / outbox patterns (Phase 2, Day 3
  of the microservices block).
- **One H2 per service, in memory:** data vanishes on restart. Fine for a
  lab; the shape (each service owns its store) is the part that transfers.

## Verification record (Chitti's VM, Mon Nov 16)

Verified by actually running the services:
- fee-service: CARD international 1000 → `{"fee":30.0}`; UPI 200 → `{"fee":2.0}`;
  unknown type → 400. ✅
- auth-service: wrong password → 401; `user/user123` → token issued. ✅
- payment-service (direct, :8082): no token → 401; tampered token → 401;
  valid token → 200; `GET /customers` = 4 SELECTs vs `GET /customers/eager`
  = 1 SELECT in the SQL log; batch-fail → 500 with counts unchanged
  [3, 3, 2] = 8 (rollback); POST with fee-service unreachable → 500 and
  count unchanged (quote-before-save). ✅
- gateway (:8080): starts (Netty), health UP, no-token and tampered-token
  requests → 401 at the edge. ✅
- All four modules package cleanly; Day 6's lab also recompiled after the
  shared SecurityConfig fix. ✅

NOT verifiable on Chitti's VM: the two JVM-to-JVM hops (payment→fee and
gateway→services). The VM's network sandbox intercepts direct TCP from Java
processes — payment-service's log shows the interceptor's own message in
place of fee-service's response ("Other TCP connections is turned off for
this assistant"). That is an environment limit, not a code path: curl
reaches every service, and each service's own behaviour above is proven.
The hops get their first full proof in the Mac run below, against pinned
expected values.

## Mac run — start order and checkpoints

Start in this order (fee first, gateway last), each in its own terminal tab,
from `~/workspace/genai-fde-lab/day07-microservices/`:

```bash
cd fee-service     && mvn spring-boot:run   # :8083
cd auth-service    && mvn spring-boot:run   # :8081
cd payment-service && mvn spring-boot:run   # :8082
cd gateway-service && mvn spring-boot:run   # :8080
```

Checkpoints (through the gateway unless stated):
1. `curl :8083/fees/quote` direct (CARD, intl, 1000) → `{"fee":30.0}`
2. `curl :8080/payments` no token → **401** (edge)
3. Login via `:8080/auth/login` → token; wrong password → 401
4. `GET :8080/payments` with token → 8 payments, each with a fee
5. `GET :8080/payments/fees-by-type` with token → `{CARD=60.0, UPI=1.5, CASH=0.0}`
6. `POST :8080/payments` (UPI, 200, customer 1) with token → id 9, **fee 2.0**
   (this response is the payment→fee hop, proven end to end)
7. Tamper one character of the token → 401
8. `POST :8080/fees/quote` WITH token → **404** (no gateway route — internal)
9. payment-service terminal: `GET :8082/customers` with token = 4 SELECTs in
   its log; `/customers/eager` = 1 SELECT
10. Stop fee-service, `POST :8080/payments` again → 500 and the count stays
    put (quote-before-save), then restart fee-service

## Interview defence lines (say them in first person)

- "I split by independent change: pricing rules change on their own schedule,
  so fees became a service; identity is sensitive and central, so auth became
  a service; payments own their data — database per service, nobody else
  touches those tables."
- "JWT is issued once and verified locally everywhere — the signature is the
  trust, so no service calls auth per request. The cost is revocation: a
  deleted user's token lives until expiry, which is why lifetimes are short."
- "I verify at the gateway AND in the service, because the gateway is not a
  security boundary — anything that can reach the service port bypasses it."
- "The fee split is the one I'd argue both ways: a shared library avoids the
  network hop and the failure mode; the service wins when the rule must
  change without redeploying callers."
- "Transactions stop at the service boundary. Inside payment-service,
  @Transactional gives me atomicity and I can prove rollback; across
  services I'd reach for the outbox pattern and sagas, not distributed XA."

## Diagrams — draw these from memory (added Nov 18, visual-learning pass)

### 1. The system map

```
                        ┌─────────────────────┐
   client ─── HTTP ───► │  gateway :8080      │  the ONLY public door
                        │  verifies JWT,      │  adds X-User header
                        │  routes by path     │
                        └───┬────────────┬────┘
                 /auth/**   │            │   /payments/**
                            ▼            ▼
                 ┌──────────────┐  ┌──────────────────┐
                 │ auth :8081   │  │ payment :8082    │
                 │ users +      │  │ owns the data    │
                 │ BCrypt,      │  │ JPA + its own DB │
                 │ signs JWT    │  │ verifies JWT too │
                 └──────────────┘  └────────┬─────────┘
                                            │ HTTP quote call
                                            ▼
                                   ┌──────────────────┐
                                   │ fee :8083        │
                                   │ Day 1 sealed     │
                                   │ switch as a      │
                                   │ service          │
                                   └──────────────────┘

   ✗ NO route from gateway to fee-service — that missing line IS
     what "internal service" means. Only payment may call fee.
```

### 2. One POST /payments, step by step

```
client ──POST /payments {UPI, 200, customer 1} + JWT──► gateway
gateway ──verify JWT signature──► ok? ──no──► 401, stops here
   │ yes
   ▼
payment ──verify JWT AGAIN (signature is the trust,
   │        it does not trust the gateway's say-so)
   ├──► HTTP GET quote ──► fee-service ──► fee = 2.0
   ├──► save payment + fee in ONE transaction (its own DB)
   ▼
200 {id: 9, fee: 2.0}

Failure branch: if anything inside payment throws, the transaction
rolls back — counts unchanged, no orphan row. (Proven in the VM run:
batch-fail returned 500 with counts unchanged.)
```

### 3. The JWT trust picture

```
auth signs ONCE ──► client carries the token ──► EVERY service
verifies the signature itself. Issue once, verify anywhere.
Nobody phones auth to ask "is this token real?" — the signature
answers it. Trade-off: a stolen token works until it expires,
because there is no central check to revoke it.
```

- Service-name DNS is enough here because Docker Compose already provides service discovery inside the Compose network; Eureka would add another moving part without solving a real problem at this scale.
- Only the gateway publishes a port because it is the single public entry point; auth, payment, and fee stay reachable only inside the Compose network, which reduces direct bypass and keeps fee-service internal.
- If fee-service dies, payment-service can still start, but payment creation/fees-by-type calls that need fee quotes will fail first because payment depends on fee-service over HTTP.

## Microservices Day 2 — Resilience4j
- Payment -> fee call protected with circuit breaker, retry with exponential backoff + jitter, bulkhead, connect/request timeouts, fallback.
- Checkpoint: fee-service stopped, fees-by-type returned fallback zeros instead of 500.
- Actuator circuitbreakers showed HALF_OPEN after open-state wait; fee restarted, normal fees returned, breaker CLOSED.
- Production warning: fallback 0.0 is lab degraded response only; payment creation must not save with guessed fee.
- RCA: Maven build failed from duplicate quote() method declaration in FeeClient; removed duplicate.
- Actuator circuitbreakers returned 401 without JWT because only health is public; verified with token instead of opening actuator publicly.
