package com.geezee.api.orders.domain;

import java.time.Instant;

/** A customer's request to cancel an order they have paid for. {@code status} is requested, approved or declined. */
public record Cancellation(String orderId, String status, String reason, String note, Instant requestedAt, Instant decidedAt) {
    public boolean open() { return "requested".equals(status); }
    public boolean approved() { return "approved".equals(status); }
}
