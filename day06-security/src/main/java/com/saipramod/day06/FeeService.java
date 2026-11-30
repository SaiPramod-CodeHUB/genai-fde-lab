package com.saipramod.day06;

/** The Day 1 fee table, unchanged — the point today is who may ask for
 *  a fee, not how the fee is computed. */
public final class FeeService {

    private FeeService() {
    }

    public static double fee(String type, boolean international) {
        return switch (type.toUpperCase()) {
            case "CARD" -> international ? 2.90 : 1.50;
            case "UPI" -> 0.0;
            case "CASH" -> 0.50;
            default -> throw new IllegalArgumentException("Unknown payment type: " + type);
        };
    }
}
