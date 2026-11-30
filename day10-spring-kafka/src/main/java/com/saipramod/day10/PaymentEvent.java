package com.saipramod.day10;

import java.math.BigDecimal;

/**
 * One payment, as it travels on the topic. {@code paymentId} is the BUSINESS
 * id — the dedupe key. It is stable across redeliveries: the same payment
 * re-sent (producer retry, crash-before-commit, webhook replay) carries the
 * same id, so the consumer can recognise it the second time.
 */
public record PaymentEvent(String paymentId, String type, BigDecimal amount, BigDecimal fee) {
}
