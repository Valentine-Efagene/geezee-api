package com.geezee.api.sales.domain;

import java.time.LocalDate;
import java.util.List;

/** {@code startsOn} and {@code endsOn} are Lagos days, both included. */
public record Sale(String id, String name, LocalDate startsOn, LocalDate endsOn, String status, List<Rule> rules) {
    public static final String DRAFT = "draft", ACTIVE = "active", ENDED = "ended";

    /** One of the two amounts is set. No option means all of the product's, and no plan means every way to pay. */
    public record Rule(String productId, String variantId, String planId, Integer percentBps, Integer amountKobo) {}

    /** draft, scheduled, live or ended. An active sale starts and ends by itself. */
    public String state(LocalDate today) {
        if (!ACTIVE.equals(status)) return status;
        return today.isBefore(startsOn) ? "scheduled" : today.isAfter(endsOn) ? ENDED : "live";
    }
}
