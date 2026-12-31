package com.geezee.api.admin.orders.domain;

import java.time.Instant;

public record PaidOrder(String id, String customerName, String customerEmail, String customerPhone, int subtotalKobo, int deliveryFeeKobo, int totalKobo,
        Instant paidAt, Instant createdAt, long productRefundedKobo, long shippingRefundedKobo, long productRemainingKobo, long shippingRemainingKobo, String deliveryStatus,
        long restockingKeptKobo) {}
