package com.geezee.api.auth.service;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class TotpTest {
    private static final byte[] SECRET = "12345678901234567890".getBytes();

    /** RFC 6238 appendix B, last six digits. */
    @Test void matchesThePublishedValues() {
        assertEquals("287082", Totp.code(SECRET, 59 / 30));
        assertEquals("081804", Totp.code(SECRET, 1111111109L / 30));
        assertEquals("005924", Totp.code(SECRET, 1234567890L / 30));
    }

    @Test void allowsOneStepEitherSide() {
        var now = Instant.ofEpochSecond(1234567890);
        long step = Totp.step(now);
        for (long near = step - 1; near <= step + 1; near++) assertEquals(near, Totp.match(SECRET, Totp.code(SECRET, near), now));
        assertEquals(-1, Totp.match(SECRET, Totp.code(SECRET, step + 2), now));
    }

    @Test void base32RoundTrips() {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Totp.base32(SECRET));
        assertArrayEquals(SECRET, Totp.fromBase32(Totp.base32(SECRET)));
    }

    @Test void namesTheBrowser() {
        assertEquals("Edge on Windows", AccountEmails.describe("Mozilla/5.0 (Windows NT 10.0) AppleWebKit/537 Chrome/140 Safari/537 Edg/140"));
        assertEquals("Safari on iPhone", AccountEmails.describe("Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) Version/19 Safari/604"));
        assertEquals("A browser we could not name", AccountEmails.describe(null));
    }
}
