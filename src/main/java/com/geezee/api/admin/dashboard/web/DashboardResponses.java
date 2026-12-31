package com.geezee.api.admin.dashboard.web;

import java.math.BigDecimal;
import java.util.List;

public final class DashboardResponses {
    private DashboardResponses() {}

    /** {@code toStock} is how many people have paid towards a piece the shop does not have yet. */
    public record Snapshot(String generatedAt, Today today, AwaitingPayment awaitingPayment, long toFulfil, List<LowStock> lowStock, List<Recent> recentOrders, List<TopProduct> topProductsMonth,
            List<CancellationRequest> cancellationRequests, long lapsedPlans, int toStock) {}

    public record CancellationRequest(String orderId, String orderNumber, String customerName, int totalKobo, String reason, String requestedAt) {}

    public record LowStock(String variantId, String productId, String sku, String label, int stock, String productName) {}

    public record TopProduct(String productName, long unitsSold, BigDecimal revenueKobo) {}

    /** Net revenue is what was collected less refunds, as on the finance summary. */
    public record Today(long netRevenueKobo, long paidOrderCount, long collectedKobo, long refundsKobo) {}

    public record AwaitingPayment(long count, long totalKobo) {}

    public record Recent(String id, String status, String customerName, int totalKobo, String createdAt, String itemsSummary, String locationLine, String orderNumber, String deliveryStatus) {}
}
