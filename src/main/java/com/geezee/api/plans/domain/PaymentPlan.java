package com.geezee.api.plans.domain;

import java.util.List;

/** {@code productIds} is empty when the plan covers every product. Percentages are in hundredths of a percent. */
public record PaymentPlan(String id, String name, String kind, boolean active, boolean allProducts, int graceDays, int cancellationFeeBps,
        List<Step> steps, List<String> productIds) {
    public static final String FULL = "full", INSTALLMENT = "installment", PREORDER = "preorder";

    public record Step(int percentBps, int daysAfter) {}

    public boolean full() { return FULL.equals(kind); }

    public boolean covers(java.util.Collection<String> products) { return allProducts || productIds.containsAll(products); }
}
