# Day 11 — Spring AI core: ChatClient + structured output

**The one idea of the day:** the fee is computed by deterministic code
(`FeeTable`, the Day 1 switch carried forward). The LLM's only job is to
*explain* that number in one sentence — and to return the explanation as a
typed Java record, not free text. LLMs that invent prices are a liability;
LLMs that explain computed prices, through a typed contract, are a feature.

## The flow

```
 FeeTable.feeFor()          PromptTemplate            ChatClient
 (code, Day 1 switch)       {method}/{amount}/{fee}   .prompt()
        |                          |                  .system(...)  <- durable instruction
        fee = 2.90                 v                  .user(...)    <- per-call data
        +----------------> rendered prompt            .advisors(SimpleLoggerAdvisor)
                                                             |
                                                             v
                                                      ChatModel (OpenAI)
                                                             |
                                                      raw JSON text
                                                             |
                                                BeanOutputConverter
                                          (schema in prompt, Jackson parse)
                                                             |
                                                             v
                                          FeeExplanation[method, fee, reason]
```

## Files and why each line exists

### pom.xml
- Parent is **spring-boot-starter-parent 3.4.4**, not the lab's usual 3.2.5:
  Spring AI 1.0.0 is built for Boot 3.4 / Spring Framework 6.2. This is still
  Spring AI **1.x** — NOT the 2.1 upgrade (2.1 requires Boot 4.2; the lab does
  not jump a major generation mid-plan — Nov 29 delta note).
- `spring-ai-bom 1.0.0` in dependencyManagement (import scope): one place
  manages every spring-ai artifact version, so the starter carries no version.
- `spring-boot-starter`, **not** starter-web: this is a `CommandLineRunner`
  CLI that must exit when done. Starter-web would start Tomcat and stay up —
  the wrong shape for a batch/CLI job.
- `spring-ai-starter-model-openai`: brings the OpenAI `ChatModel` and the
  auto-configured `ChatClient.Builder` bean.
- `spring-boot-starter-test`: JUnit + Mockito for the offline stub test.

### FeeTable.java
- Day 1's flat fee table (INTL 2.90 / DOM 1.50 / UPI 0 / CASH 0.50), unchanged.
- Null method and negative amount are rejected up front (Day 1's compact-
  constructor discipline, in static-method form).
- The switch is over a **String — an open set** — so a throwing `default` is
  REQUIRED. Contrast Day 1: the sealed-type switch was exhaustive and a
  `default` would have been a bug. Same syntax, opposite rule — the set being
  open or closed decides.

### FeeExplanation.java
- A record with three components. `.entity(FeeExplanation.class)` makes
  BeanOutputConverter append this record's JSON schema to the prompt and
  Jackson-parse the reply into it. The record IS the contract.

### FeeExplainerApp.java
- Constructor-injects `ChatClient.Builder` (auto-configured because a
  ChatModel is on the classpath) and builds one `ChatClient`.
- Step 1 prints the FeeTable check — proves the deterministic half before any
  network exists.
- Step 2 renders a `PromptTemplate` and prints it — proves named substitution
  happened (no `{method}` left) without spending a token.
- Step 3 is the live call: `.system(...)` carries the durable instruction
  ("JSON only, no prose"), `.user(...)` carries per-call data, the
  `SimpleLoggerAdvisor` logs request + raw response, `.entity(...)` parses.
- The live call is wrapped in try/catch ON PURPOSE: with no key, steps 1–2
  still prove their checkpoints and the failure line names itself, instead of
  a stack trace burying what already worked.

### StubChatModelTest.java
- Mockito stub of `ChatModel` returning canned JSON. Everything downstream —
  ChatClient, advisors, BeanOutputConverter, Jackson — runs for real.
- This is the no-key, no-network, no-token proof that the parsing path works.
  The only thing a live call adds is a real model's text instead of canned.

## What breaks, and why (the RCA table)

| Symptom | Root cause | Fix |
|---|---|---|
| `.entity()` throws on parse | Model added prose around the JSON ("Sure! Here is…") — the converter parses the whole reply | "Reply with JSON only, no prose" in the SYSTEM message + retry. Never string surgery on the reply. |
| App starts a web server and never exits | starter-web on the classpath | Use plain `spring-boot-starter` for CLI runs. |
| "no ReactiveWebServerFactory bean defined" at startup (his Mac run, Dec 3) | Spring AI's OpenAI module pulls in spring-webflux (WebClient-based client). Boot deduces the app type from the classpath: WebFlux present, MVC absent → REACTIVE → it looks for a reactive web server bean, finds none, fails fast | `spring.main.web-application-type=none` in application.properties — a CLI app declares "no web server" instead of letting Boot guess |
| 401 from OpenAI | `OPENAI_API_KEY` unset (the properties default `missing-key` was used) or the key is wrong | Export the real key; the pre-run check `echo $OPENAI_API_KEY \| cut -c1-4` → `sk-p…` proves it's set without printing it. |
| BUILD FAILURE resolving spring-ai | BOM or starter version not managed / wrong Boot generation | spring-ai-bom 1.0.0 + Boot 3.4.4 parent, as in this pom. |

## Token cost note
Structured output is not free: the record's JSON schema rides inside EVERY
prompt that asks for `.entity(...)`. Three fields here — trivial. A 30-field
record on a high-volume endpoint is a real line item. Say this in interviews;
it's the cost nobody mentions.

## System vs user — the rule
- **System** = durable instructions: role, format, hard rules. Set once, true
  for every call.
- **User** = per-call data: this method, this amount, this fee.
Mixing them (instructions rebuilt per call inside the user text) is how
prompts rot: untestable, unreusable, and the format rule gets edited by
accident. Templates beat string concat for the same reason: named
substitution, reusable, and the rendered text can be asserted in a test.

## Runbook (Mac)

```bash
cd ~/workspace/genai-fde-lab/day11-spring-ai
mvn -q clean compile          # checkpoint: BUILD SUCCESS
echo $OPENAI_API_KEY | cut -c1-4   # checkpoint: sk-p… (if empty, export the key first)
mvn -q spring-boot:run        # checkpoints below
mvn test                      # checkpoint: StubChatModelTest passes, fee 2.9
```

Expected run output, in order:
1. `FeeTable check: feeFor(CARD_INTERNATIONAL, 1000) = 2.9`
2. `Rendered prompt: Explain in one sentence why a CARD_INTERNATIONAL payment of 1000 costs a fee of 2.9.`
3. Advisor DEBUG log: the request prompt, then the raw model response.
4. `ChatClient result: FeeExplanation[method=CARD_INTERNATIONAL, fee=2.9, reason=<one sentence>]`
   — or, without a key: `LIVE CALL FAILED: ...` and the day still counts,
   because `mvn test` proves the parsing path offline.

## Interview defence lines (say them in first person)
1. "I don't let the model compute money. My fee table — plain Java, tested —
   computes the fee; the model only explains it, and it returns the
   explanation as a typed record, not prose I have to scrape."
2. "Structured output in Spring AI is a converter contract: the schema goes
   into the prompt, Jackson parses the reply. When a model adds prose, the
   parse throws — the fix is a JSON-only system instruction and a retry,
   never string surgery."
3. "System messages hold durable instructions; user messages hold per-call
   data. Same separation as a stored procedure versus its parameters."
4. "I test the AI path offline with a stub ChatModel returning canned JSON —
   the whole client and converter chain runs, no key, no tokens. That's the
   same instinct as contract-first parsing from my SOAP work: the shape is
   the contract, the transport is replaceable."
5. "I build on Spring AI 1.x / Boot 3 in my lab, and I'm tracking 2.1 on
   Boot 4.2 — where ChatMemory is deprecated for the new Session API."

## YOUR WORDS (write these yourself — this section is graded, not copied)
- ChatClient vs calling the OpenAI REST API directly — what does the
  abstraction buy, in your words:
- What exactly breaks when the model adds prose, and why is the fix where it
  is:
- System vs user, one sentence each:
