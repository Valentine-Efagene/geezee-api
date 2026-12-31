package com.geezee.api.admin.dashboard.domain;

import java.math.BigDecimal;
import java.time.Instant;

public final class DashboardRows {
    private DashboardRows() {}

    public record Stats(long paidOrderCount, long count, long totalKobo, long lapsed) {}

    public record LowStock(String variantId, String productId, String sku, String label, int stock, String productName) {}

    public record RecentOrder(String id, String status, String customerName, int totalKobo, Instant createdAt, String city, String state, boolean pickup, String deliveryStatus) {}

    public record Item(String productName, String variantLabel, int quantity) {}

    public record TopProduct(String productName, long unitsSold, BigDecimal revenueKobo) {}
}
