package com.saipramod.day11;

/**
 * The deterministic fee table — the Day 1 fee switch, carried forward.
 *
 * The design rule of Day 11 lives here: the fee is computed by CODE, never by
 * the LLM. The model's only job is to explain a number this class produced.
 * An LLM that invents prices is a liability; an LLM that explains a computed
 * price is a feature.
 */
public final class FeeTable {

    private FeeTable() {
        // Static-only utility — no instances.
    }

    public static double feeFor(String method, double amount) {
        if (method == null) {
            throw new IllegalArgumentException("method must not be null");
        }
        if (amount < 0) {
            throw new IllegalArgumentException("amount must not be negative: " + amount);
        }
        // Open set (a String, not a sealed type), so a throwing default is
        // REQUIRED — contrast Day 1, where the sealed switch needed none.
        return switch (method) {
            case "CARD_INTERNATIONAL" -> 2.90;
            case "CARD_DOMESTIC" -> 1.50;
            case "UPI" -> 0.0;
            case "CASH" -> 0.50;
            default -> throw new IllegalArgumentException("unknown method: " + method);
        };
    }
}
