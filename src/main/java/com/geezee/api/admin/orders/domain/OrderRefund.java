package com.geezee.api.admin.orders.domain;

import java.time.Instant;

public record OrderRefund(String id, int productRefundKobo, int shippingRefundKobo, int withheldProductKobo,
        String note, Instant createdAt) {}
