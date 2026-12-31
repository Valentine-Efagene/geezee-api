package com.geezee.api.orders.domain;

import java.time.Instant;
import java.time.LocalDate;

public final class OrderRows {
    private OrderRows() {}

    public record Order(String id, String userId, String status, String customerName, String customerPhone, String customerEmail,
            boolean pickup, String deliveryLocationId, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String paymentAccessToken,
            String paystackReference, String paystackTransactionId, Instant createdAt, Instant paidAt, Instant updatedAt, PlanTerms plan) {}

    /** Copied from the payment plan at checkout. {@code cancellationFeeKobo} is null until a part-paid order is being cancelled. */
    public record PlanTerms(String id, String name, String kind, int graceDays, int feeBps, Integer cancellationFeeKobo) {
        public boolean full() { return "full".equals(kind); }
    }

    /** {@code dueOn} is a Lagos calendar day, and null until the first payment. */
    public record Installment(int position, int amountKobo, int daysAfter, LocalDate dueOn, Instant paidAt) {}

    /** One Paystack payment link. {@code paidAt} is null while nobody has paid on it. */
    public record OrderPayment(String id, String orderId, String reference, int amountKobo, String transaction, Integer feeKobo,
            Instant paidAt, Instant createdAt) {}

    public record NewOrder(String id, String userId, String reference, String customerName, String customerPhone, String customerEmail,
            boolean pickup, String locationId, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String paymentAccessToken, String idempotencyKey,
            PlanTerms plan) {}

    public record Item(String productName, String variantLabel, int quantity, int unitPriceKobo, String colour, String imageUrl) {}

    public record Variant(String id, String productId, String label, int stock, int priceKobo, String productName, String productStatus,
            String colour, String imageUrl) {}

    public record Restock(String variantId, int quantity) {}
}
