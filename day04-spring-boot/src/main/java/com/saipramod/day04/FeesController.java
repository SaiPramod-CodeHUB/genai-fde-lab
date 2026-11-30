package com.saipramod.day04;

import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The same fee table as Day 1 (Fees.java), now behind HTTP — so the
 * auto-configuration you are studying has something real to serve:
 *  - international card 2.90, domestic card 1.50, UPI 0, cash 0.50.
 *
 * Why a String path variable instead of the sealed PaymentMethod?
 * The Day 1 switch was exhaustive because the type was sealed (closed
 * set, compiler-checked, no default needed). A URL path is an open set —
 * anyone can type /fees/bitcoin — so this switch MUST have a default,
 * and the honest default is 400, not a made-up fee. Open set vs closed
 * set is the same rule as Day 3's StreamsLab fee() switch.
 */
@RestController
public class FeesController {

    public record FeeResponse(String type, BigDecimal fee) {
    }

    @GetMapping("/fees/{type}")
    public FeeResponse fee(@PathVariable String type) {
        BigDecimal fee = switch (type) {
            case "card-intl" -> new BigDecimal("2.90");
            case "card-domestic" -> new BigDecimal("1.50");
            case "upi" -> BigDecimal.ZERO;
            case "cash" -> new BigDecimal("0.50");
            default -> throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "unknown payment type: " + type);
        };
        return new FeeResponse(type, fee);
    }
}
