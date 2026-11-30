package com.saipramod.day05;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The fee maths lives here, not in the entity and not in the
 * controller: one place, tested by the same numbers as Day 3.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final CustomerRepository customers;

    public PaymentService(PaymentRepository payments, CustomerRepository customers) {
        this.payments = payments;
        this.customers = customers;
    }

    /** The Day 3 StreamsLab formula, unchanged: CARD 2% domestic /
     *  3% international, UPI 1%, CASH 0. */
    public static double fee(Payment p) {
        return switch (p.getType()) {
            case "CARD" -> p.getAmount() * (p.isInternational() ? 0.03 : 0.02);
            case "UPI" -> p.getAmount() * 0.01;
            default -> 0.0;
        };
    }

    public List<Payment> allPayments() {
        return payments.findAll();
    }

    /** Fee totals by type, grouped exactly like Day 3's groupingBy —
     *  only now the rows come from the database. Expected:
     *  {CARD=60.0, UPI=1.5, CASH=0.0}. */
    public Map<String, Double> feesByType() {
        return payments.findAll().stream()
                .collect(Collectors.groupingBy(
                        Payment::getType,
                        Collectors.summingDouble(PaymentService::fee)));
    }

    /**
     * LAZY version — the N+1 demo. findAll() runs 1 SELECT for the
     * customers; then getPayments().size() runs 1 SELECT per customer
     * (3 more here). Watch the SQL log: 4 SELECTs for 3 customers.
     * This method is @Transactional so the lazy loads happen inside
     * a session — without it, touching getPayments() outside a
     * transaction throws LazyInitializationException. That exception
     * is the classic symptom of "I returned an entity and something
     * touched a lazy field after the session closed."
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

    /** EAGER version — same result, one SELECT (JOIN FETCH via the
     *  @Query on findAllWithPayments). Watch the SQL log: 1 SELECT. */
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
     * operation, and the controller stays thin.
     */
    @Transactional
    public Payment create(String type, double amount, boolean international, Long customerId) {
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new IllegalArgumentException("no customer: " + customerId));
        return payments.save(new Payment(type, amount, international, customer));
    }

    /**
     * The rollback proof. Two rows are saved, then a RuntimeException
     * is thrown — and @Transactional rolls BOTH saves back, because
     * the default rule is: rollback on RuntimeException (not on a
     * checked Exception). After this call, GET /payments still shows 8.
     * If this method were not @Transactional, the first save would
     * have committed already and the count would be 9.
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
