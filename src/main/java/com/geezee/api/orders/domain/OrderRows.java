package com.geezee.api.orders.domain;

import java.time.Instant;

public final class OrderRows {
    private OrderRows() {}

    public record Order(String id, String userId, String status, String customerName, String customerPhone, String customerEmail,
            boolean pickup, String deliveryLocationId, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String paymentAccessToken,
            String paystackReference, String paystackTransactionId, Instant createdAt, Instant paidAt, Instant updatedAt) {}

    public record NewOrder(String id, String userId, String reference, String customerName, String customerPhone, String customerEmail,
            boolean pickup, String locationId, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String paymentAccessToken, String idempotencyKey) {}

    public record Item(String productName, String variantLabel, int quantity, int unitPriceKobo, String colour, String imageUrl) {}

    public record Variant(String id, String label, int stock, int priceKobo, String productName, String productStatus,
            String colour, String imageUrl) {}

    public record Restock(String variantId, int quantity) {}
}
