package com.saipramod.day10;

import java.math.BigDecimal;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Dedupe logic with no broker: an in-memory H2 is enough to prove the
 *  primary-key mechanism. The live Kafka proof is the Mac run. */
class LedgerServiceTest {

    private LedgerService ledger;

    @BeforeEach
    void setUp() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:ledgertest;DB_CLOSE_DELAY=-1");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        // Fresh tables per test: the in-memory DB outlives one test method
        // (DB_CLOSE_DELAY=-1), so drop first or the second setUp fails with
        // "table already exists".
        jdbc.execute("DROP TABLE IF EXISTS ledger_naive");
        jdbc.execute("DROP TABLE IF EXISTS ledger");
        jdbc.execute("CREATE TABLE ledger_naive (id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                + " payment_id VARCHAR(50) NOT NULL, type VARCHAR(20) NOT NULL,"
                + " amount DECIMAL(10,2) NOT NULL, fee DECIMAL(10,2) NOT NULL)");
        jdbc.execute("CREATE TABLE ledger (payment_id VARCHAR(50) PRIMARY KEY,"
                + " type VARCHAR(20) NOT NULL, amount DECIMAL(10,2) NOT NULL,"
                + " fee DECIMAL(10,2) NOT NULL, processed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        ledger = new LedgerService(jdbc);
    }

    @Test
    void dedupeSecondDeliveryIsSkipped() {
        PaymentEvent e = new PaymentEvent("card-1", "CARD",
                new BigDecimal("1000"), new BigDecimal("2.90"));
        assertTrue(ledger.recordDeduped(e));
        assertFalse(ledger.recordDeduped(e));
        assertEquals(1, ledger.countDeduped());
        assertEquals(new BigDecimal("1000.00"), ledger.sumAmountDeduped());
    }

    @Test
    void naiveDoubleCounts() {
        PaymentEvent e = new PaymentEvent("card-1", "CARD",
                new BigDecimal("1000"), new BigDecimal("2.90"));
        ledger.recordNaive(e);
        ledger.recordNaive(e);
        // 2 rows — the duplicate is NOT caught. That is the bug Proof A shows live.
        assertEquals(2, ledger.countNaive());
        assertEquals(new BigDecimal("2000.00"), ledger.sumAmountNaive());
    }
}
