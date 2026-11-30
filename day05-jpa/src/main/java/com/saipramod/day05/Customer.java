package com.saipramod.day05;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * One row in the CUSTOMER table. The payments list is the N+1 demo:
 * it is LAZY (the default for @OneToMany, and the correct default),
 * so loading customers does NOT load their payments — until code
 * touches customer.getPayments(), which fires one extra SELECT per
 * customer. That is the N+1 problem, and GET /customers shows it
 * in the SQL log; GET /customers/eager fixes it with one JOIN FETCH.
 */
@Entity
@Table(name = "customer")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @OneToMany(mappedBy = "customer", fetch = FetchType.LAZY)
    private List<Payment> payments = new ArrayList<>();

    protected Customer() {
    }

    public Customer(String name) {
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public List<Payment> getPayments() {
        return payments;
    }
}
