package com.saipramod.day10;

import java.math.BigDecimal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * The two ledgers. Same events, two rules:
 *
 * <ul>
 *   <li>{@code ledger_naive} — no dedupe. Every delivery becomes a row,
 *       duplicates included. This is what "at-least-once without dedupe"
 *       looks like as a number.</li>
 *   <li>{@code ledger} — deduped. {@code payment_id} is the PRIMARY KEY, so
 *       the INSERT either lands (first delivery) or fails on the key
 *       (redelivery) — atomically, inside the database. Two racing consumers
 *       cannot both slip through, which a check-then-insert in application
 *       code cannot promise.</li>
 * </ul>
 *
 * Honest limit: this H2 file is a single-process store. It proves the
 * mechanism (dedupe on business id, enforced by a unique constraint). In
 * production the dedupe store is the same transactional database as the
 * business write — one transaction, row + dedupe record together — or a
 * shared store every consumer can see. A per-process in-memory set would
 * lose the dedupe state on restart, which is exactly when redelivery
 * happens.
 */
@Service
public class LedgerService {

    private final JdbcTemplate jdbc;

    public LedgerService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Naive write: no dedupe. Every delivery becomes a row. */
    public void recordNaive(PaymentEvent e) {
        jdbc.update("INSERT INTO ledger_naive (payment_id, type, amount, fee) VALUES (?,?,?,?)",
                e.paymentId(), e.type(), e.amount(), e.fee());
    }

    /**
     * Dedupe write. Returns true if this delivery was new, false if the
     * payment was already recorded (a redelivery / duplicate).
     */
    public boolean recordDeduped(PaymentEvent e) {
        try {
            jdbc.update("INSERT INTO ledger (payment_id, type, amount, fee) VALUES (?,?,?,?)",
                    e.paymentId(), e.type(), e.amount(), e.fee());
            return true;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    /**
     * Force H2 to flush committed rows to the database file. Without this,
     * a hard halt can discard inserts still sitting in H2's write buffer —
     * which makes the crash proof kill the DB writes along with the ack,
     * instead of isolating the ack (the one variable under test).
     * Found the hard way on Dec 3 — see PaymentConsumer's crash branch.
     */
    public void flush() {
        jdbc.execute("CHECKPOINT");
    }

    public int countNaive() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ledger_naive", Integer.class);
    }

    public int countDeduped() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ledger", Integer.class);
    }

    public BigDecimal sumAmountNaive() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM ledger_naive", BigDecimal.class);
    }

    public BigDecimal sumFeeNaive() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(fee),0) FROM ledger_naive", BigDecimal.class);
    }

    public BigDecimal sumAmountDeduped() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM ledger", BigDecimal.class);
    }

    public BigDecimal sumFeeDeduped() {
        return jdbc.queryForObject("SELECT COALESCE(SUM(fee),0) FROM ledger", BigDecimal.class);
    }

    public void printReport() {
        System.out.println("=== LEDGER REPORT ===");
        System.out.println("naive  : rows=" + countNaive()
                + " amount=" + sumAmountNaive() + " fee=" + sumFeeNaive());
        System.out.println("deduped: rows=" + countDeduped()
                + " amount=" + sumAmountDeduped() + " fee=" + sumFeeDeduped());
    }
}
