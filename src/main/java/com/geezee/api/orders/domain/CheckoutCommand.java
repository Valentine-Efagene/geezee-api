package com.geezee.api.orders.domain;

import com.geezee.api.location.domain.DeliveryAddress;
import java.util.List;

/** {@code delivery} is null for pickup. */
public record CheckoutCommand(String customerName, String customerPhone, String customerEmail,
        String idempotencyKey, boolean pickup, DeliveryAddress delivery, List<Line> lines) {
    public record Line(String variantId, int quantity) {}
}
