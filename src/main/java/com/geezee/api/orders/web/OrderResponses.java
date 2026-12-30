package com.geezee.api.orders.web;

import com.geezee.api.deliveries.web.DeliveryResponses.Tracking;
import java.util.List;

public final class OrderResponses {
    private OrderResponses() {}

    public record Checkout(String paymentAccessToken, String paystackReference, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String orderId) {}

    public record Payment(String checkoutUrl) {}

    public record Delivery(String state, String city, String address, String line, String recipientFirstName, String recipientLastName,
            String phone, String whatsappNumber, String landmark) {}

    /** The label names the colour when there was a choice. Orders from before colours have no colour or photo. */
    public record OrderItem(String productName, String variantLabel, int quantity, int unitPriceKobo, String colour, String imageUrl) {}

    /** Business days after payment. The dates are null until the order is paid. */
    public record Estimate(int minDays, int maxDays, String from, String to) {}

    /** Only for the buyer. {@code payBefore} is null unless it is unpaid; {@code cancel} is "now", "request" or null. */
    public record BuyerActions(String orderId, String payBefore, String cancel, boolean receipt) {}

    /** {@code reason} and {@code note} are null unless the buyer is asking. */
    /** {@code shopReason} and {@code decidedBy} are for the shop, and null for the customer. */
    public record CancellationView(String status, String reason, String note, String requestedAt, String decidedAt,
            boolean byShop, String shopReason, String decidedBy) {}

    public record Receipt(String fileName, String html) {}

    /**
     * The name, email, phone and street are null unless the buyer is asking: see {@code OrdersService.view}. {@code trackingKey}
     * opens tracking later, sent as the {@code paymentAccessToken}, and expires.
     */
    public record PublicOrder(String id, String status, String customerName, String customerEmail, String customerPhone, int subtotalKobo,
            int deliveryFeeKobo, int totalKobo, String createdAt, String orderNumber, Delivery delivery, List<OrderItem> items,
            boolean pickup, String pickupAddress, Tracking tracking, String paidAt, Estimate deliveryEstimate,
            BuyerActions actions, CancellationView cancellation, long refundedKobo, String trackingKey) {}

    public record TrackedOrder(String orderNumber, String status, String createdAt, String paidAt, String deliverySummary,
            List<OrderItem> items, boolean pickup, String pickupAddress, Tracking tracking, Estimate deliveryEstimate,
            BuyerActions actions, CancellationView cancellation, long refundedKobo) {}
}
