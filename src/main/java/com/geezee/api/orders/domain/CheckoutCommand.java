package com.geezee.api.orders.domain;

import com.geezee.api.location.domain.DeliveryAddress;
import java.util.List;

public record CheckoutCommand(String customerName, String customerPhone, String customerEmail,
        String idempotencyKey, DeliveryAddress delivery, List<Line> lines) {
    public record Line(String variantId, int quantity) {}
}
