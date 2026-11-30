package com.saipramod.day07.payment;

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
 * One row in the CUSTOMER table — Day 5's entity, unchanged. The
 * payments list is still the N+1 demo: LAZY, so GET /customers fires
 * 1 + N SELECTs and GET /customers/eager fixes it with one JOIN FETCH.
 * Splitting into microservices did not change anything inside this
 * service's database — a useful reminder that most "microservices
 * problems" are still ordinary JPA problems wearing a network.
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
