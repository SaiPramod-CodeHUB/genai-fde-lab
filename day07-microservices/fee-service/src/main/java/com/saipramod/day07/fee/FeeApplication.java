package com.saipramod.day07.fee;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * fee-service — owns ONE thing: the fee rules.
 *
 * On Day 1 the fee table was a static method in the same process as
 * everything else. On Day 5 it moved into PaymentService. Today it is
 * its own deployable, because fee rules are the kind of thing a
 * business changes on its own schedule (a pricing team should be able
 * to ship a new rate without redeploying the payments database app).
 * That "changes independently → deploys independently" test is the
 * honest reason to split a service out — not "microservices are
 * modern".
 */
@SpringBootApplication
public class FeeApplication {

    public static void main(String[] args) {
        SpringApplication.run(FeeApplication.class, args);
    }
}
