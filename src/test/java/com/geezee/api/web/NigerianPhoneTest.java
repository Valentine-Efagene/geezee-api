package com.geezee.api.web;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class NigerianPhoneTest {
    @Test
    void acceptsLocalAndInternationalForms() {
        assertEquals("+2348031234567", NigerianPhone.require("08031234567"));
        assertEquals("+2348031234567", NigerianPhone.require("0803 123 4567"));
        assertEquals("+2348031234567", NigerianPhone.require("+2348031234567"));
        assertEquals("+2348031234567", NigerianPhone.require("2348031234567"));
        assertEquals("+2348031234567", NigerianPhone.require("+234 803 123 4567"));
        assertEquals("+2348031234567", NigerianPhone.require("23408031234567"));
    }

    @Test
    void rejectsShortOrForeignNumbers() {
        assertThrows(BadRequestException.class, () -> NigerianPhone.require("12345"));
        assertThrows(BadRequestException.class, () -> NigerianPhone.require("+1 202 555 0100"));
        assertNull(NigerianPhone.normalize(""));
        assertNull(NigerianPhone.optional("  "));
    }
}
