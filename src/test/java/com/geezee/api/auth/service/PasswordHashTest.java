package com.geezee.api.auth.service;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class PasswordHashTest {
    @Test
    void verifiesNestFormatsWithCorrectUnicodeNormalization() {
        String phc = "$scrypt$ln=17,r=8,p=1$Z2VlemVlLXRlc3Qtc2FsdA$B73ckUWteNUapiDPzIvBVKsOP58cF4hCld5jaDtMr5U";
        String legacy = "scrypt:Z2VlemVlLXRlc3Qtc2FsdA==:Z/+O9sP3/jZTUjlABBBBeNwt++Cb765VezO6ykoqIacEnFT/ss9q5wZBdPvVl8CogZ16O3MHUu9RFF/HWc1/rA==";
        assertTrue(PasswordHash.verify("Ｆancy-password",phc));
        assertTrue(PasswordHash.verify("Ｆancy-password",legacy));
        assertFalse(PasswordHash.verify("Fancy-password",legacy));
        assertFalse(PasswordHash.verify("anything",phc.replace("ln=17","ln=99")));
    }

    @Test
    void emitsUnpaddedPhcAndChecksPassword() {
        var stored = PasswordHash.hash("my-test-password",10);
        assertTrue(stored.matches("\\$scrypt\\$ln=10,r=8,p=1\\$[A-Za-z0-9+/]+\\$[A-Za-z0-9+/]+"));
        assertTrue(PasswordHash.verify("my-test-password",stored));
        assertFalse(PasswordHash.verify("wrong-password",stored));
    }
}
