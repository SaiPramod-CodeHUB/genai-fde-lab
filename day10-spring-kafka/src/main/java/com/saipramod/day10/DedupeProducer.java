package com.saipramod.day10;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Sends the six payments. The producer is deliberately boring: acks=all +
 * idempotent producer (Day 8), key = paymentId, one partition so the
 * consumer reads them in exactly this order — the crash point in Proof A/B
 * is deterministic.
 */
@Component
public class DedupeProducer {

    private final KafkaTemplate<String, String> kafka;
    private final FeeService fees;
    private final ObjectMapper mapper;
    private final String topic;

    public DedupeProducer(KafkaTemplate<String, String> kafka, FeeService fees,
                          ObjectMapper mapper,
                          @Value("${app.topic:payments-dedupe}") String topic) {
        this.kafka = kafka;
        this.fees = fees;
        this.mapper = mapper;
        this.topic = topic;
    }

    /** The six payments, in fixed order. Amounts sum to 2000.00, fees to 5.40. */
    public static List<PaymentEvent> payments(FeeService fees) {
        return List.of(
                new PaymentEvent("card-1", "CARD", new BigDecimal("1000"), fees.fee("CARD", true)),
                new PaymentEvent("card-2", "CARD", new BigDecimal("500"), fees.fee("CARD", false)),
                new PaymentEvent("upi-1", "UPI", new BigDecimal("200"), fees.fee("UPI", false)),
                new PaymentEvent("upi-2", "UPI", new BigDecimal("150"), fees.fee("UPI", false)),
                new PaymentEvent("cash-1", "CASH", new BigDecimal("100"), fees.fee("CASH", false)),
                new PaymentEvent("cash-2", "CASH", new BigDecimal("50"), fees.fee("CASH", false)));
    }

    /** Sends the six payments once — or twice each when {@code sendTwice} is
     *  set (the webhook-retry analogue: the same business id delivered twice). */
    public void sendAll(boolean sendTwice) {
        int rounds = sendTwice ? 2 : 1;
        for (int r = 0; r < rounds; r++) {
            for (PaymentEvent e : payments(fees)) {
                try {
                    kafka.send(topic, e.paymentId(), mapper.writeValueAsString(e));
                } catch (Exception ex) {
                    throw new IllegalStateException("Failed to serialise " + e.paymentId(), ex);
                }
                System.out.println("SENT " + e.paymentId()
                        + " type=" + e.type() + " amount=" + e.amount() + " fee=" + e.fee());
            }
        }
        kafka.flush();
    }
}
