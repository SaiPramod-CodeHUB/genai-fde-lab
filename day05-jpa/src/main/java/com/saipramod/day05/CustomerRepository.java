package com.saipramod.day05;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    // The N+1 fix, as an explicit fetch join: load customers AND their
    // payments in one SELECT. Compare with plain findAll() in the SQL
    // log — 1 query here vs 1 + N.
    // Why @Query and not just @EntityGraph on this method name?
    // @EntityGraph only changes HOW a query fetches; it does not supply
    // the query. On a custom name like findAllWithPayments, Spring Data
    // still tries to derive a query from the name and fails at startup
    // ("No property 'findAllWithPayments' found"). The @Query supplies
    // the query; the join fetch supplies the single-SELECT behaviour.
    // Alternative that also works: @EntityGraph on an override of
    // findAll() itself — same fetch plan, no custom name at all.
    // DISTINCT is needed because the join multiplies customer rows
    // (one row per payment); without it a customer with 3 payments
    // would come back 3 times.
    @Query("select distinct c from Customer c left join fetch c.payments")
    List<Customer> findAllWithPayments();
}
