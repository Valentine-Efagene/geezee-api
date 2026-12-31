package com.geezee.api.orders.domain;

import com.geezee.api.location.domain.DeliveryAddress;
import java.util.List;

/**
 * {@code planId} is null to pay in full. {@code expectedTotalKobo} is the total the shopper was shown, or null when the site did not say.
 * {@code delivery} is null for pickup. {@code addressId} selects a saved address for a signed-in customer.
 */
public record CheckoutCommand(String customerName, String customerPhone, String customerEmail,
        String idempotencyKey, boolean pickup, String addressId, boolean saveAddress, DeliveryAddress delivery, List<Line> lines,
        String planId, Integer expectedTotalKobo) {
    public record Line(String variantId, int quantity) {}
}
