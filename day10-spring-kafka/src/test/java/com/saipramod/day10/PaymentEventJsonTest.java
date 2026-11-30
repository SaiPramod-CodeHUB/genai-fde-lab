package com.saipramod.day10;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The event must survive a JSON round-trip — the producer writes JSON, the
 *  consumer reads it back. A poison message is one that fails this step. */
class PaymentEventJsonTest {

    @Test
    void roundTrip() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        PaymentEvent e = new PaymentEvent("card-1", "CARD",
                new BigDecimal("1000"), new BigDecimal("2.90"));
        PaymentEvent back = mapper.readValue(mapper.writeValueAsString(e), PaymentEvent.class);
        assertEquals(e, back);
    }
}
