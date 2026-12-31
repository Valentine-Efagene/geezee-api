package com.geezee.api.admin.orders.domain;

import java.time.Instant;

public record OrderRefund(String id, int productRefundKobo, int shippingRefundKobo, int withheldProductKobo, int netRefundKobo,
        String method, String status, String paystackRefundId, String note, Instant createdAt,
        Instant processedAt, int restockingKeptKobo) {}
