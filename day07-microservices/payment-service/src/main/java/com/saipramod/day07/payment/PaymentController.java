package com.saipramod.day07.payment;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Thin controller (Day 5, unchanged): translates HTTP to service calls
 * and entities to DTO records. It never returns a JPA entity directly —
 * serialising an entity would touch lazy fields outside the transaction
 * and either N+1 the response or throw LazyInitializationException.
 * DTOs are the boundary. Every endpoint here requires a valid JWT —
 * that rule lives in SecurityConfig, not in this class.
 */
@RestController
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    public record PaymentDto(Long id, String type, double amount, boolean international, double fee) {
    }

    public record CreatePaymentRequest(String type, double amount, boolean international, Long customerId) {
    }

    private PaymentDto toDto(Payment p) {
        return new PaymentDto(p.getId(), p.getType(), p.getAmount(), p.isInternational(), service.fee(p));
    }

    @GetMapping("/payments")
    public List<PaymentDto> payments() {
        return service.allPayments().stream().map(this::toDto).toList();
    }

    @GetMapping("/payments/fees-by-type")
    public Map<String, Double> feesByType() {
        return service.feesByType();
    }

    @GetMapping("/customers")
    public List<PaymentService.CustomerDto> customersLazy() {
        return service.customersLazy();
    }

    @GetMapping("/customers/eager")
    public List<PaymentService.CustomerDto> customersEager() {
        return service.customersEager();
    }

    @PostMapping("/payments")
    public PaymentDto create(@RequestBody CreatePaymentRequest req) {
        try {
            // Quote BEFORE saving: if fee-service is unreachable this
            // throws here, nothing is persisted, and the client gets a
            // clean failure instead of a saved payment whose fee call
            // died afterwards. (The first verification run did it the
            // other way and left exactly that orphan save behind —
            // see notes.md.)
            double fee = service.quoteFee(req.type(), req.international(), req.amount());
            Payment saved = service.create(req.type(), req.amount(), req.international(), req.customerId());
            return new PaymentDto(saved.getId(), saved.getType(), saved.getAmount(),
                    saved.isInternational(), fee);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/payments/batch-fail")
    public void batchFail() {
        // The IllegalStateException propagates as a 500; the point is
        // the database, not the status code — the payment count must
        // not move.
        service.createTwoThenFail();
    }
}
