package com.geezee.api.orders.web;

import java.util.List;

public final class OrderResponses {
    private OrderResponses() {}

    public record Checkout(String paymentAccessToken, String paystackReference, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String orderId) {}

    public record Payment(String checkoutUrl) {}

    public record Delivery(String state, String city, String address, String line) {}

    public record OrderItem(String productName, String variantLabel, int quantity, int unitPriceKobo) {}

    public record PublicOrder(String id, String status, String customerName, String customerEmail, int subtotalKobo,
            int deliveryFeeKobo, int totalKobo, String createdAt, String orderNumber, Delivery delivery, List<OrderItem> items) {}
}
