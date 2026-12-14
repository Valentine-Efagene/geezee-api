package com.geezee.api.web;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;

public final class ApiTime {
    private static final DateTimeFormatter ISO = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();

    private ApiTime() {}

    public static String iso(Instant value) {
        return value == null ? null : ISO.format(value);
    }
}
