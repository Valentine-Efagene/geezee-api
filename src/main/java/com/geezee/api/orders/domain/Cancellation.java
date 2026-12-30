package com.geezee.api.orders.domain;

import java.time.Instant;

/**
 * A customer's request to cancel an order they have paid for, or the shop cancelling one itself, which has a
 * {@code shopReason}. {@code status} is requested, approved or declined. A shop's own stays "requested" only until its
 * refund is sent. {@code decidedBy} is an email address.
 */
public record Cancellation(String orderId, String status, String reason, String note, Instant requestedAt, Instant decidedAt,
        String shopReason, String decidedBy) {
    public boolean byShop() { return shopReason != null; }
    public boolean open() { return "requested".equals(status); }
    public boolean approved() { return "approved".equals(status); }
}
