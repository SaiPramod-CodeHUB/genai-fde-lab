package com.saipramod.day07.payment;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One row in the PAYMENT table — Day 5's entity, unchanged. Same
 * 8-payment dataset (data.sql), so the fee totals that come back
 * through the gateway must still be CARD 60.0, UPI 1.5, CASH 0.0.
 * Only now each fee is computed by fee-service, not locally — if the
 * totals change, the bug is in the service call, not the maths.
 *
 * The fee is still NOT a column: it is derived (now remotely), and
 * derived values that can be recomputed should not be stored — they
 * go stale the day the rates change.
 */
@Entity
@Table(name = "payment")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String type;          // CARD | UPI | CASH
    private double amount;
    private boolean international;

    // Many payments belong to one customer. LAZY is the default for
    // @ManyToOne and the right one here: loading a payment should not
    // drag its customer (and the customer's whole payment list) along.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private Customer customer;

    protected Payment() {
        // JPA needs a no-arg constructor; keep it protected so nobody
        // constructs an empty Payment by accident in application code.
    }

    public Payment(String type, double amount, boolean international, Customer customer) {
        this.type = type;
        this.amount = amount;
        this.international = international;
        this.customer = customer;
    }

    public Long getId() {
        return id;
    }

    public String getType() {
        return type;
    }

    public double getAmount() {
        return amount;
    }

    public boolean isInternational() {
        return international;
    }

    public Customer getCustomer() {
        return customer;
    }
}
