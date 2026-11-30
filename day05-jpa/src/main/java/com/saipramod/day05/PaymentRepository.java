package com.saipramod.day05;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    // Derived query: Spring Data builds "select ... where type = ?"
    // from the method name. No @Query, no SQL written by hand.
    List<Payment> findByType(String type);
}
