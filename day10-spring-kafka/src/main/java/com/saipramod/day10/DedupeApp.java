package com.saipramod.day10;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * One jar, three modes ({@code --app.mode=...}):
 *
 * <ul>
 *   <li>{@code produce} — send the six payments (or twelve with
 *       {@code --app.send-twice=true}), then exit. The listener is disabled
 *       in this mode ({@code --app.listener.enabled=false}).</li>
 *   <li>{@code consume} — run the listener. Exits ~10 s after the last
 *       message (see {@link PaymentConsumer#idleCheck()}).</li>
 *   <li>{@code report} — print both ledgers' counts and sums, then exit.</li>
 * </ul>
 */
@SpringBootApplication
@EnableScheduling
public class DedupeApp implements CommandLineRunner {

    private final ApplicationContext ctx;
    private final DedupeProducer producer;
    private final LedgerService ledger;

    public DedupeApp(ApplicationContext ctx, DedupeProducer producer, LedgerService ledger) {
        this.ctx = ctx;
        this.producer = producer;
        this.ledger = ledger;
    }

    public static void main(String[] args) {
        SpringApplication.run(DedupeApp.class, args);
    }

    @Override
    public void run(String... args) {
        String mode = ctx.getEnvironment().getProperty("app.mode", "consume");
        switch (mode) {
            case "produce" -> {
                boolean sendTwice = Boolean.parseBoolean(
                        ctx.getEnvironment().getProperty("app.send-twice", "false"));
                producer.sendAll(sendTwice);
                System.out.println("PRODUCE DONE — exiting.");
                SpringApplication.exit(ctx, () -> 0);
            }
            case "report" -> {
                ledger.printReport();
                SpringApplication.exit(ctx, () -> 0);
            }
            case "consume" ->
                    System.out.println("CONSUME MODE — listener running; app exits ~10 s after the last message.");
            default -> {
                System.out.println("Unknown app.mode=" + mode + " (use produce | consume | report). Exiting.");
                SpringApplication.exit(ctx, () -> 1);
            }
        }
    }
}
