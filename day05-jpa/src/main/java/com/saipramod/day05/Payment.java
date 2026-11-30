package com.saipramod.day05;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One row in the PAYMENT table. This is the same 8-payment dataset as
 * Day 3 (StreamsLab) — same amounts, same types — so the fee totals from
 * the database must match the in-memory Streams totals exactly:
 * CARD 60.0, UPI 1.5, CASH 0.0. If they don't, the bug is in the mapping,
 * not the maths.
 *
 * The fee itself is NOT a column: it is derived from type + amount +
 * international by PaymentService.fee(), the Day 3 formula (CARD 2%
 * domestic / 3% international, UPI 1%, CASH 0). Derived values that can
 * be recomputed from the row should not be stored — they go stale.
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
