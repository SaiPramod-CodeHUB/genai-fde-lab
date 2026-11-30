# Day 4 — Spring Boot 3 internals: auto-configuration + Actuator (Thu Nov 12, 2026)

## Run it (on your Mac — the normal path)
```
cd ~/genai-fde-lab/day04-spring-boot
mvn spring-boot:run
```
Then in a second terminal:
```
curl localhost:8080/fees/upi            # expect {"type":"upi","fee":0}
curl localhost:8080/fees/card-intl     # expect {"type":"card-intl","fee":2.90}
curl localhost:8080/fees/card-domestic # expect {"type":"card-domestic","fee":1.50}
curl localhost:8080/fees/cash          # expect {"type":"cash","fee":0.50}
curl -s -o /dev/null -w "%{http_code}\n" localhost:8080/fees/bitcoin  # expect 400
curl localhost:8080/actuator/health    # expect "status":"UP"
curl localhost:8080/actuator/conditions | python3 -m json.tool | head -40
```
Stop the app with Ctrl+C. End-of-day commit (your standing habit):
`git status` → `git add .` → `git commit -m "Day 4: Spring Boot internals"` → `git push`.

## Checkpoints (verified in this workspace, Nov 12 — Java 21.0.13, Spring Boot 3.2.5)
- App starts: `Started Day04Application in 4.573 seconds`.
- `/fees/upi` → `{"type":"upi","fee":0}` · `/fees/card-intl` → `2.90` · `/fees/card-domestic` → `1.50` · `/fees/cash` → `0.50` — the exact Day 1 fee table (Fees.java: INTL 2.90 / CARD 1.50 / UPI 0 / CASH 0.50).
- `/fees/bitcoin` → HTTP 400 (open set — a URL can be anything, so the switch needs a default; see FeesController).
- `/actuator/health` → `{"status":"UP", ...}` with `diskSpace` and `ping` components (show-details=always).
- `/actuator/conditions` → 147 positive matches, 290 negative matches.
  - Matched: `DispatcherServletAutoConfiguration`, `WebMvcAutoConfiguration`, `HttpEncodingAutoConfiguration`, `ErrorMvcAutoConfiguration`.
  - Did NOT match: `DataSourceAutoConfiguration` (no DataSource on the classpath — no JDBC starter), `RabbitHealthContributorAutoConfiguration` (no RabbitMQ classes).
- `/actuator/info` → `{}` — empty because no info is configured yet; that is expected, not a failure.

## How to read /actuator/conditions (the Day 4 skill)
Each entry is an auto-configuration class plus the `@Conditional` that decided it:
- `positiveMatches` = condition true → the beans were created. Example: `DispatcherServletAutoConfiguration` matched on `OnClassCondition` (DispatcherServlet + Spring MVC on the classpath, which `spring-boot-starter-web` put there) and `OnWebApplicationCondition`.
- `negativeMatches` = condition false → nothing was created. Example: `DataSourceAutoConfiguration` did not match because no `javax.sql.DataSource` / JDBC driver class is on the classpath.
- Interview line: "Auto-configuration is just conditional bean registration. Starters put classes on the classpath; `@ConditionalOnClass` / `@ConditionalOnMissingBean` / `@ConditionalOnProperty` decide; `/actuator/conditions` is the receipt."

## The mechanism, in one paragraph (reference — your own-words version is the evening check)
`@SpringBootApplication` is three annotations: `@SpringBootConfiguration` (this class configures), `@EnableAutoConfiguration` (read `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` from every jar on the classpath and apply each entry whose conditions match), and `@ComponentScan` (pick up `@RestController` etc. in this package). A starter is a dependency bundle, not code: `spring-boot-starter-web` brings Tomcat + Spring MVC, which makes the web auto-configurations' `@ConditionalOnClass` true; `spring-boot-starter-actuator` brings the actuator endpoints, which is why `/actuator/health` and `/actuator/conditions` exist at all — remove that starter and both 404. `application.properties` only *tunes* what the auto-configurations expose (`management.endpoints.web.exposure.include=health,info,conditions,metrics` — health/info are exposed by default, conditions is not).

## Root-cause story from building this lab — the `-parameters` 500 (read this, it is a real one)
- **What broke:** the first verified run here started fine and `/actuator/health` was UP, but every `/fees/*` call returned HTTP 500.
- **Why:** Spring could not bind the `@PathVariable String type` — the error was `IllegalArgumentException: Name for argument of type [java.lang.String] not specified, and parameter name information not available via reflection. Ensure that the compiler uses the '-parameters' flag.` The code was compiled with plain `javac`, which drops parameter names by default, so at runtime Spring saw an unnamed `String` and had nothing to match `{type}` against.
- **Diagnostic:** the stack trace named the exact resolver (`AbstractNamedValueMethodArgumentResolver`) and the exact fix (`-parameters` flag) — Actuator being UP while the endpoint 500'd proved the app and DispatcherServlet were fine and the fault was in argument resolution, not in auto-configuration.
- **Fix + why it matters to you:** recompiling with `javac -parameters` made every `/fees/*` call return the right fee. On your Mac you run `mvn spring-boot:run`, and the `spring-boot-starter-parent` POM already sets `<parameters>true</parameters>` for the compiler plugin — so this cannot bite you through Maven. It bites only if you ever compile Spring code by hand with `javac` and forget the flag. That is also why the pom here uses the parent instead of a bare project like Days 1–3: the parent is what carries the Java version, the `-parameters` flag, and the dependency versions.

## Verification honesty note
This lab was verified in this workspace by compiling with `javac -parameters` and running the app with the exact jars Maven resolves (Spring Boot 3.2.5 / Spring Framework 6.1.6 / Tomcat 10.1.20 / Micrometer 1.12.5) — every checkpoint above is a real curl result from that run. It was NOT verified with `mvn` here, because this workspace's Maven cannot reach Maven Central (its HTTPS is blocked by the egress proxy; `curl` to the same repo works, which is how the two missing Actuator jars were fetched). Your Mac runs Maven normally, so `mvn spring-boot:run` is still the path — if Maven on your Mac ever fails to download, paste the error and we diagnose it there; do not assume this workspace's proxy problem is yours.

## Line-by-line walkthrough
- `pom.xml` — parent `spring-boot-starter-parent:3.2.5` supplies dependency versions + compiler settings (`java.version=21`, `-parameters`). `spring-boot-starter-web` = Tomcat + Spring MVC (makes the web auto-configs match). `spring-boot-starter-actuator` = the `/actuator/*` endpoints. `spring-boot-maven-plugin` = `mvn spring-boot:run` + executable jar. Alternative: drop the parent and import `spring-boot-dependencies` as a BOM — same versions, more XML, no compiler defaults.
- `Day04Application.java` — `@SpringBootApplication` (the three-in-one above) + `SpringApplication.run(...)`, which creates the context, runs auto-configuration, starts Tomcat on 8080. No other code needed: the framework does the wiring.
- `FeesController.java` — `@RestController` (found by component scan) + `@GetMapping("/fees/{type}")`. The `switch` on a String is an open set, so it has a `default` that throws `ResponseStatusException(400)` — contrast Day 1, where the sealed `PaymentMethod` switch needed no default because the compiler proved exhaustiveness. `FeeResponse` is a record, so Jackson serialises it to `{"type":...,"fee":...}` with no getters written by hand. Alternative: `@RequestParam` (`/fees?type=upi`) — path variable was chosen because the type *is* the resource.
- `application.properties` — `server.port=8080` (the default, stated explicitly so a clash has an obvious place to fix). `management.endpoints.web.exposure.include` is the allow-list: health/info are on by default, conditions/metrics are not. `show-details=always` turns health from `{"status":"UP"}` into the diskSpace/ping detail. Alternative: expose everything with `*` — fine locally, never in production (it also exposes `env`, which can leak secrets).

## What is still yours to do today (not done for you)
- Run it on your Mac and report the two conditions entries (one matched, one not matched) — that is the Step 4 checkpoint.
- Day 2 Step 8 (c) — why `join()` matters when virtual threads are daemon — and the Day 3 evening quiz (Q1–Q5 + summary) are still owed from yesterday; they ride in today's sessions, see the Day 4 plan in chat.
- Tonight 8:41 PM: Day 4 evening quiz — 3 questions on auto-configuration/Actuator from this build + 2 reviews (Day 1 +3 topics).
