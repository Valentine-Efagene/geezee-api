package com.geezee.api.admin.orders.web;

import com.geezee.api.deliveries.web.DeliveryResponses;
import com.geezee.api.ledger.web.LedgerResponses.Journal;
import com.geezee.api.orders.web.OrderResponses.CancellationTerms;
import com.geezee.api.orders.web.OrderResponses.CancellationView;
import com.geezee.api.orders.web.OrderResponses.Delivery;
import com.geezee.api.orders.web.OrderResponses.PlanView;
import java.util.List;

public final class AdminOrderResponses {
    private AdminOrderResponses() {}

    public record Paid(String id, String customerName, String customerEmail, String customerPhone, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String paidAt, String createdAt,
            long productRefundedKobo, long shippingRefundedKobo, long productRemainingKobo, long shippingRemainingKobo, String orderNumber, String itemsSummary, long totalRemainingKobo, String refundStatus,
            String deliveryStatus, long restockingKeptKobo) {}

    public record Details(String id, String customerName, String customerEmail, String customerPhone, int subtotalKobo, int deliveryFeeKobo, int totalKobo, String status, String createdAt, String paystackReference, String paystackTransactionId,
            String orderNumber, String paidAt, Delivery delivery, List<Line> items, List<Refund> refunds, Caps refundCaps, List<Journal> journal,
            boolean pickup, DeliveryResponses.Details tracking, String refundStatus, CancellationView cancellation,
            DeliveryResponses.Choices deliveryChoices, boolean canCancel, Integer paystackFeeKobo,
            PlanView plan, CancellationTerms cancellationTerms) {}

    /** An order still being paid for. {@code late} is past its due date; {@code lapsed} is also past the days its plan allows. */
    public record PartPaid(String id, String orderNumber, String customerName, String customerEmail, String customerPhone, String itemsSummary,
            String planName, String planKind, int totalKobo, int paidKobo, int outstandingKobo, Integer nextAmountKobo, String nextDueOn,
            boolean late, boolean lapsed, String createdAt, boolean cancelling) {}

    public record Caps(int productRefundedKobo, int shippingRefundedKobo, int productRemainingKobo, int shippingRemainingKobo) {}

    public record Line(String productName, String variantLabel, int quantity, int unitPriceKobo, long lineTotalKobo,
            String colour, String imageUrl, Integer wasPriceKobo) {}

    public record Refund(String id, int productRefundKobo, int shippingRefundKobo, int withheldProductKobo, int netRefundKobo,
            String method, String status, String paystackRefundId, String note, String createdAt,
            String processedAt, int restockingKeptKobo) {}
}
