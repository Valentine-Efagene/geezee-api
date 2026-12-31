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
    /** {@code wasPriceKobo} is the usual price of a piece bought in a sale. */
    public record OrderItem(String productName, String variantLabel, int quantity, int unitPriceKobo, String colour, String imageUrl, Integer wasPriceKobo) {}

    /** Business days after payment. The dates are null until the order is paid. */
    public record Estimate(int minDays, int maxDays, String from, String to) {}

    /** Only for the buyer. {@code payBefore} is null unless it is unpaid; {@code cancel} is "now", "request" or null. */
    public record BuyerActions(String orderId, String payBefore, String cancel, boolean receipt) {}

    /** {@code reason} and {@code note} are null unless the buyer is asking. */
    /** {@code shopReason} and {@code decidedBy} are for the shop, and null for the customer. */
    public record CancellationView(String status, String reason, String note, String requestedAt, String decidedAt,
            boolean byShop, String shopReason, String decidedBy) {}

    /**
     * An order paid in parts. The next payment is null when there is none to make. {@code late} is past its due date, and
     * {@code lapsed} is also past the days the plan allows. {@code feeBps} is kept from what was paid if the customer cancels.
     */
    /** {@code waitingForStock} is a pre-order whose piece is not in the shop yet. */
    public record PlanView(String name, String kind, int paidKobo, int outstandingKobo, Integer nextAmountKobo, String nextDueOn,
            boolean late, boolean lapsed, boolean canPay, int feeBps, int graceDays, Integer cancellationFeeKobo,
            boolean waitingForStock, List<InstallmentView> payments) {}

    /** {@code dueOn} is a day such as 2026-12-30, and null until the first payment. {@code paidAt} is null until it is covered. */
    public record InstallmentView(int position, int amountKobo, int daysAfter, String dueOn, String paidAt) {}

    public record CancellationTerms(int feeKobo, int refundKobo) {}

    /** Prices as they are now. The first three are for paying in full; each plan has its own. {@code dueOn} counts from today. */
    public record Quote(int subtotalKobo, int deliveryFeeKobo, List<QuoteLine> lines, List<QuotePlan> plans) {}

    public record QuoteLine(String variantId, int quantity, int unitPriceKobo, Integer wasPriceKobo) {}

    public record QuotePlan(String id, String name, String kind, int subtotalKobo, List<QuoteLine> lines, int totalKobo, int feeBps, int graceDays, List<QuotePayment> payments) {}

    public record QuotePayment(int amountKobo, String dueOn) {}

    public record Receipt(String fileName, String html) {}

    /**
     * The name, email, phone and street are null unless the buyer is asking: see {@code OrdersService.view}. {@code trackingKey}
     * opens tracking later, sent as the {@code paymentAccessToken}, and expires.
     */
    public record PublicOrder(String id, String status, String customerName, String customerEmail, String customerPhone, int subtotalKobo,
            int deliveryFeeKobo, int totalKobo, String createdAt, String orderNumber, Delivery delivery, List<OrderItem> items,
            boolean pickup, String pickupAddress, Tracking tracking, String paidAt, Estimate deliveryEstimate,
            BuyerActions actions, CancellationView cancellation, long refundedKobo, String trackingKey, PlanView plan) {}

    public record TrackedOrder(String orderNumber, String status, String createdAt, String paidAt, String deliverySummary,
            List<OrderItem> items, boolean pickup, String pickupAddress, Tracking tracking, Estimate deliveryEstimate,
            BuyerActions actions, CancellationView cancellation, long refundedKobo, PlanView plan) {}
}
