package com.saipramod.day07.payment;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Day 5's service with ONE change that matters: fee() no longer
 * computes anything — it asks fee-service, over HTTP, via FeeClient.
 *
 * Everything else (transactions, the N+1 pair, the rollback proof) is
 * Day 5 unchanged, because splitting a system into services does not
 * repeal how JPA and transactions work inside one service.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final CustomerRepository customers;
    private final FeeClient fees;

    public PaymentService(PaymentRepository payments, CustomerRepository customers, FeeClient fees) {
        this.payments = payments;
        this.customers = customers;
        this.fees = fees;
    }

    /** The fee for one payment — from fee-service, not a local formula.
     *  The totals must still come out CARD 60.0 / UPI 1.5 / CASH 0.0:
     *  the rule didn't change, only its address did. */
    public double fee(Payment p) {
        return fees.quote(p.getType(), p.isInternational(), p.getAmount());
    }

    /** Quotes a fee WITHOUT saving anything. The create flow calls
     *  this FIRST: if fee-service is down, the request fails before a
     *  single row is written — no saved-but-unpriced payment. And the
     *  network call stays OUTSIDE the database transaction: holding a
     *  transaction (and its connection) open across an HTTP call is
     *  how connection pools die under load. */
    public double quoteFee(String type, boolean international, double amount) {
        return fees.quote(type, international, amount);
    }

    public List<Payment> allPayments() {
        return payments.findAll();
    }

    /** Fee totals by type, grouped exactly like Day 3's groupingBy —
     *  except every fee() inside it is now an HTTP call. Eight payments
     *  = eight calls for this one request. That chattiness is the real
     *  cost of splitting, and the fixes (a batch endpoint on
     *  fee-service, caching rates, or going back to a shared library)
     *  are a theory topic in notes.md — know the cost before you split. */
    public Map<String, Double> feesByType() {
        return payments.findAll().stream()
                .collect(Collectors.groupingBy(
                        Payment::getType,
                        Collectors.summingDouble(this::fee)));
    }

    /**
     * LAZY version — the N+1 demo (Day 5, unchanged). findAll() runs 1
     * SELECT for the customers; getPayments() then runs 1 SELECT per
     * customer (3 more). Watch the SQL log: 4 SELECTs for 3 customers.
     * @Transactional so the lazy loads happen inside a session —
     * without it, touching getPayments() outside a transaction throws
     * LazyInitializationException.
     */
    @Transactional(readOnly = true)
    public List<CustomerDto> customersLazy() {
        return customers.findAll().stream()
                .map(c -> new CustomerDto(
                        c.getId(), c.getName(),
                        c.getPayments().size(),
                        c.getPayments().stream().mapToDouble(Payment::getAmount).sum()))
                .toList();
    }

    /** EAGER version — same result, one SELECT (JOIN FETCH). */
    @Transactional(readOnly = true)
    public List<CustomerDto> customersEager() {
        return customers.findAllWithPayments().stream()
                .map(c -> new CustomerDto(
                        c.getId(), c.getName(),
                        c.getPayments().size(),
                        c.getPayments().stream().mapToDouble(Payment::getAmount).sum()))
                .toList();
    }

    /**
     * One payment, one transaction: the save either commits whole or
     * not at all. @Transactional on the service method (not the
     * controller) is the rule — transactions belong to the business
     * operation. Optional (Java 8) does the missing-customer check:
     * findById returns Optional<Customer>, orElseThrow turns "absent"
     * into the exception the controller maps to a 400.
     */
    @Transactional
    public Payment create(String type, double amount, boolean international, Long customerId) {
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("no customer: " + customerId));
        return payments.save(new Payment(type, amount, international, customer));
    }

    /**
     * The rollback proof (Day 5, unchanged). Two rows are saved, then a
     * RuntimeException is thrown — @Transactional rolls BOTH back
     * (default rule: rollback on RuntimeException). After this call,
     * GET /payments still shows the old count. Note the boundary: this
     * transaction covers THIS service's database only. It cannot roll
     * back a call already made to fee-service — cross-service
     * consistency needs the outbox/saga patterns from Phase 2.
     */
    @Transactional
    public void createTwoThenFail() {
        Customer customer = customers.findById(1L).orElseThrow();
        payments.save(new Payment("CARD", 10, false, customer));
        payments.save(new Payment("UPI", 10, false, customer));
        throw new IllegalStateException("simulated failure after two saves — watch the rollback");
    }

    public record CustomerDto(Long id, String name, int paymentCount, double totalAmount) {
    }
}
