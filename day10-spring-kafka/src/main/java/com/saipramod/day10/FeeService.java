package com.saipramod.day10;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * The Day 1 fee table, reused so this lab's numbers tie back to Day 1 / Day 3.
 * The lab is about dedupe, not fees — the table is fixed input, not the thing
 * under test.
 */
@Component
public class FeeService {

    public BigDecimal fee(String type, boolean international) {
        return switch (type) {
            case "CARD" -> international ? new BigDecimal("2.90") : new BigDecimal("1.50");
            case "UPI" -> BigDecimal.ZERO;
            case "CASH" -> new BigDecimal("0.50");
            default -> throw new IllegalArgumentException("Unknown type: " + type);
        };
    }
}
