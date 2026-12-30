package com.geezee.api.payments.service;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class PaystackFeeTest {
    private static Integer fee(String payment) throws Exception { return PaystackClient.fee(new ObjectMapper().readTree(payment)); }

    @Test void readsWhatPaystackReports() throws Exception {
        assertEquals(150, fee("{\"amount\":10000,\"fees\":150}"));
        assertEquals(150, fee("{\"amount\":\"10000\",\"fees\":\"150\"}"));
        assertEquals(0, fee("{\"amount\":10000,\"fees\":0}"));
    }

    @Test void neverGuesses() throws Exception {
        for (var fees : new String[] {"null", "\"\"", "-1", "10001", "{}", "\"abc\""})
            assertNull(fee("{\"amount\":10000,\"fees\":" + fees + "}"), fees);
        assertNull(fee("{\"amount\":10000}"));
    }
}
