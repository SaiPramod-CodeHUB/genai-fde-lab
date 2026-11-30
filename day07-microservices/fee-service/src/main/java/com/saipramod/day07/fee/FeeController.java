package com.saipramod.day07.fee;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * POST /fees/quote {"type":"CARD","international":true,"amount":1000}
 *   → 200 {"fee":30.0}
 *   → 400 on an unknown type or a negative amount
 *
 * Stateless and side-effect free: the same request always gives the
 * same answer, nothing is stored. That is what makes this service
 * trivially scalable and trivially testable — and it is also why it
 * was safe to leave it without its own database.
 */
@RestController
public class FeeController {

    public record QuoteRequest(String type, boolean international, double amount) {
    }

    public record QuoteResponse(double fee) {
    }

    @PostMapping("/fees/quote")
    public QuoteResponse quote(@RequestBody QuoteRequest request) {
        if (request.amount() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "amount must be >= 0");
        }
        try {
            PaymentMethod method = PaymentMethod.from(request.type(), request.international());
            return new QuoteResponse(request.amount() * PaymentMethod.rateFor(method));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
