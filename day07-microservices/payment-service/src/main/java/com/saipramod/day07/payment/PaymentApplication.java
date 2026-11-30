package com.saipramod.day07.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * payment-service — owns the payments data and the payments API.
 *
 * Day 5's JPA app, promoted into a service: same entities, same
 * dataset, same N+1 lesson — now behind JWT verification, and getting
 * its fees from fee-service over HTTP instead of a local formula.
 */
@SpringBootApplication
public class PaymentApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentApplication.class, args);
    }
}
