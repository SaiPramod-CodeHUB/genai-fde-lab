package com.saipramod.day10;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The consumer. One method, three ideas:
 *
 * <ol>
 *   <li><b>Manual ack, after the write.</b> The offset is committed only
 *       after the ledger row is written. Crash between the write and the ack
 *       and the message is redelivered — that is the Apple duplicate-message
 *       scenario, reproduced on purpose.</li>
 *   <li><b>Dedupe on the business id.</b> In dedupe mode the redelivery hits
 *       the {@code ledger} primary key and is skipped, not re-processed.
 *       The duplicate is still acked — it was already processed, so moving
 *       the offset past it is safe.</li>
 *   <li><b>Poison goes to the DLQ, not the partition.</b> A message that
 *       cannot be parsed throws inside the listener; the error handler
 *       (see {@link DedupeConfig}) retries twice, then publishes it to
 *       {@code payments-dedupe-dlt} and acks. The partition never stalls.</li>
 * </ol>
 */
@Component
public class PaymentConsumer {

    private final LedgerService ledger;
    private final ObjectMapper mapper;
    private final ApplicationContext ctx;
    private final boolean dedupe;
    private final int crashAfter;

    private int processed;
    private long lastSeenMillis;
    private final long startedAtMillis = System.currentTimeMillis();

    public PaymentConsumer(LedgerService ledger, ObjectMapper mapper, ApplicationContext ctx,
                           @Value("${app.dedupe:false}") boolean dedupe,
                           @Value("${app.crash-after:0}") int crashAfter) {
        this.ledger = ledger;
        this.mapper = mapper;
        this.ctx = ctx;
        this.dedupe = dedupe;
        this.crashAfter = crashAfter;
    }

    @KafkaListener(topics = "${app.topic:payments-dedupe}", groupId = "${app.group:g-naive}",
            autoStartup = "${app.listener.enabled:true}",
            containerFactory = "kafkaListenerContainerFactory")
    public void onMessage(String value, Acknowledgment ack) throws Exception {
        // Throws on poison JSON -> DefaultErrorHandler -> DLQ after 2 retries.
        PaymentEvent e = mapper.readValue(value, PaymentEvent.class);

        if (dedupe) {
            boolean isNew = ledger.recordDeduped(e);
            System.out.println((isNew ? "PROCESSED " : "DUPLICATE-SKIPPED ") + e.paymentId()
                    + " amount=" + e.amount() + " fee=" + e.fee());
        } else {
            ledger.recordNaive(e);
            System.out.println("PROCESSED(naive) " + e.paymentId()
                    + " amount=" + e.amount() + " fee=" + e.fee());
        }

        lastSeenMillis = System.currentTimeMillis();
        processed++;

        if (crashAfter > 0 && processed == crashAfter) {
            // Simulated crash: the row is in the ledger, but the offset is
            // NOT acked — on restart this message is redelivered.
            // halt() skips shutdown hooks, like a real kill -9.
            System.out.println("SIMULATED CRASH after " + processed
                    + " messages — exiting WITHOUT acking " + e.paymentId());
            System.out.flush();
            // Make the ledger rows durable BEFORE the kill, so the crash
            // isolates exactly one variable: the missing ack.
            // Found the hard way (Dec 3, his Mac): without this flush,
            // halt(1) also discarded run 1's inserts from H2's write
            // buffer. card-1's offset was committed but its row vanished —
            // the run showed a LOSS (5 rows) instead of the duplicate
            // (7 rows) the proof is built to show. On the VM verification
            // run the writes happened to land in time; on a fast Mac they
            // did not. Timing, not logic — and timing is not a proof.
            ledger.flush();
            Runtime.getRuntime().halt(1);
        }
        ack.acknowledge();
    }

    /**
     * Idle shutdown so every run is scriptable: exit 10 s after the last
     * message, or 30 s after startup if nothing arrived (e.g. a re-run with
     * nothing new). The report step needs the JVM gone — H2 file mode does
     * not allow two JVMs on the same file.
     */
    @Scheduled(fixedRate = 2000)
    public void idleCheck() {
        long now = System.currentTimeMillis();
        if (processed > 0 && lastSeenMillis > 0 && now - lastSeenMillis > 10_000) {
            System.out.println("IDLE 10 s after " + processed + " messages — shutting down.");
            SpringApplication.exit(ctx, () -> 0);
        } else if (processed == 0 && now - startedAtMillis > 30_000) {
            System.out.println("IDLE 30 s with no new messages — shutting down.");
            SpringApplication.exit(ctx, () -> 0);
        }
    }
}
