package com.saipramod.day11;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.Map;

/**
 * Day 11 — Spring AI core in one run:
 *   1) FeeTable computes the fee (deterministic code).
 *   2) PromptTemplate renders the user prompt (named substitution).
 *   3) ChatClient calls the model and parses the reply into a record.
 * The SimpleLoggerAdvisor makes steps 2–3 visible in the log: the exact
 * request prompt AND the raw model response, before parsing.
 */
@SpringBootApplication
public class FeeExplainerApp implements CommandLineRunner {

    static final String USER_TEMPLATE =
            "Explain in one sentence why a {method} payment of {amount} costs a fee of {fee}.";

    private final ChatClient chatClient;

    // Spring AI auto-configures a ChatClient.Builder bean when a ChatModel
    // (here: OpenAI's) is on the classpath. We build ONE ChatClient from it.
    public FeeExplainerApp(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    public static void main(String[] args) {
        SpringApplication.run(FeeExplainerApp.class, args);
    }

    @Override
    public void run(String... args) {
        // 1) The deterministic fee — computed by code, never by the model.
        double fee = FeeTable.feeFor("CARD_INTERNATIONAL", 1000);
        System.out.println("FeeTable check: feeFor(CARD_INTERNATIONAL, 1000) = " + fee);

        // 2) PromptTemplate proof — the rendered text has no {placeholders} left.
        Prompt prompt = new PromptTemplate(USER_TEMPLATE).create(Map.of(
                "method", "CARD_INTERNATIONAL",
                "amount", 1000,
                "fee", fee));
        System.out.println("Rendered prompt: " + prompt.getContents());

        // 3) The live call — system carries the durable instruction (JSON only),
        //    user carries the per-call data. .entity() parses into the record.
        try {
            FeeExplanation explanation = chatClient.prompt()
                    .system("You explain payment fees in one sentence. Reply with JSON only, no prose.")
                    .user(u -> u.text(USER_TEMPLATE)
                            .param("method", "CARD_INTERNATIONAL")
                            .param("amount", 1000)
                            .param("fee", fee))
                    .advisors(new SimpleLoggerAdvisor())
                    .call()
                    .entity(FeeExplanation.class);
            System.out.println("ChatClient result: " + explanation);
        } catch (Exception e) {
            // No key / no network / model added prose — the run still proves
            // steps 1–2, and the offline stub test proves the parsing path.
            System.out.println("LIVE CALL FAILED: " + e.getMessage());
            System.out.println("The offline stub test (mvn test) is the no-key proof that the parsing path works.");
        }
    }
}
