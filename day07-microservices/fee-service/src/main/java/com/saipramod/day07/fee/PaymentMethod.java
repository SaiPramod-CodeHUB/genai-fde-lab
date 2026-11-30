package com.saipramod.day07.fee;

/**
 * Day 1's sealed hierarchy, back for its third job.
 *
 * The set of payment methods is CLOSED — card, UPI, cash, nothing
 * else — so it is modelled as a sealed interface with exactly three
 * implementations, written as records nested in this one file (when
 * every implementation lives in the same file, the compiler infers
 * the permits list; that is why there is no explicit `permits` here —
 * compare Day 1, where the types were separate files and permits had
 * to be spelled out).
 *
 * The payoff is the same as Day 1: the switch in rateFor() has NO
 * default branch, so the day someone adds a fourth payment method,
 * this code stops compiling until the new rate is decided. A pricing
 * rule that cannot be silently forgotten — exactly what you want from
 * the service that owns pricing.
 *
 * The rates are the Day 3 / Day 5 formula, unchanged:
 * CARD 2% domestic / 3% international, UPI 1%, CASH 0.
 */
public sealed interface PaymentMethod {

    record CardPayment(boolean international) implements PaymentMethod {
    }

    record UpiPayment() implements PaymentMethod {
    }

    record CashPayment() implements PaymentMethod {
    }

    /** The rate for this method, as a fraction of the amount. */
    static double rateFor(PaymentMethod method) {
        // Pattern matching for switch (Java 17+): each case binds the
        // matched record to a variable AND the compiler proves the
        // switch is exhaustive over the sealed set. No default — a
        // default would switch that proof off.
        return switch (method) {
            case CardPayment card -> card.international() ? 0.03 : 0.02;
            case UpiPayment upi -> 0.01;
            case CashPayment cash -> 0.0;
        };
    }

    /** Builds the right record from the wire format. This switch is
     *  over a String — an OPEN set (any string can arrive over HTTP) —
     *  so it needs the opposite treatment from rateFor: a default that
     *  rejects. Closed set → exhaustive switch, no default. Open set →
     *  default that throws. Same keyword, opposite discipline. */
    static PaymentMethod from(String type, boolean international) {
        if (type == null || type.isBlank()) {          // isBlank: Java 11
            throw new IllegalArgumentException("type is required");
        }
        return switch (type.toUpperCase()) {
            case "CARD" -> new CardPayment(international);
            case "UPI" -> new UpiPayment();
            case "CASH" -> new CashPayment();
            default -> throw new IllegalArgumentException("Unknown payment type: " + type);
        };
    }
}
