package com.saipramod.day10;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FeeServiceTest {

    private final FeeService fees = new FeeService();

    @Test
    void cardInternational() {
        assertEquals(new BigDecimal("2.90"), fees.fee("CARD", true));
    }

    @Test
    void cardDomestic() {
        assertEquals(new BigDecimal("1.50"), fees.fee("CARD", false));
    }

    @Test
    void upiIsFree() {
        assertEquals(BigDecimal.ZERO, fees.fee("UPI", false));
    }

    @Test
    void cashFee() {
        assertEquals(new BigDecimal("0.50"), fees.fee("CASH", false));
    }
}
