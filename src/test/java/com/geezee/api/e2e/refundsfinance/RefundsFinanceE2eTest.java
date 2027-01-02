package com.geezee.api.e2e.refundsfinance;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Refunds and finance", purpose = "Paid orders, refunds and Paystack settlements reach the ledger to the kobo, and refunds can never exceed what was paid.")
class RefundsFinanceE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private String admin, orderId, unpaid;

    private Response refund(Object... fields) {
        return post("/admin/finance/refunds", with(with(map("orderId", orderId), "method", "MANUAL_TRANSFER"), fields), admin);
    }
    private tools.jackson.databind.JsonNode order() { return get("/admin/orders/" + orderId, admin).expect(200).body(); }

    @Test @Order(1) @DisplayName("A paid order shows in finance with nothing refunded, and how far its delivery has got")
    void paidOrder() {
        admin = adminToken();
        var variant = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 9)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        unpaid = post("/checkout", order(variant, 1)).expect(201).body().path("orderId").asString();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        orderId = placed.path("orderId").asString();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), TOTAL, 1, null).expect(200);
        var paid = get("/admin/orders", admin).expect(200).body();
        assertEquals(1, paid.size());
        assertEquals("paid", paid.get(0).path("refundStatus").asString());
        assertEquals(TOTAL, paid.get(0).path("totalRemainingKobo").asInt());
        assertTrue(paid.get(0).path("deliveryStatus").isNull());
        put("/admin/orders/" + orderId + "/delivery", map("status", "preparing"), admin).expect(200);
        assertEquals("preparing", get("/admin/orders", admin).expect(200).body().get(0).path("deliveryStatus").asString());
    }

    @Test @Order(2) @DisplayName("Refunds need an amount, a paid order and stay within what was paid")
    void refundRules() {
        refund().expect(400);
        refund("productRefundKobo", PRICE + 1).expect(400);
        refund("shippingRefundKobo", DELIVERY_FEE + 1).expect(400);
        refund("productRefundKobo", -5).expect(400);
        post("/admin/finance/refunds", map("orderId", unpaid, "productRefundKobo", 100, "method", "MANUAL_TRANSFER"), admin).expect(400);
    }

    @Test @Order(3) @DisplayName("A 10% restocking fee refunds the other 90%")
    void restocking() {
        refund("productDeductionPercent", 10, "shippingRefundKobo", 0, "note", "Opened box").expect(201);
        var refunds = order().path("refunds");
        assertEquals(1, refunds.size());
        assertEquals(9_000_000, refunds.get(0).path("productRefundKobo").asInt());
        assertEquals(PRICE / 10, order().path("refundCaps").path("productRemainingKobo").asInt());
    }

    @Test @Order(4) @DisplayName("A second refund is limited to the remainder")
    void secondRefund() {
        refund("productRefundKobo", 1_000_001).expect(400);
        refund("shippingRefundKobo", DELIVERY_FEE).expect(201);
        refund("shippingRefundKobo", 1).expect(400);
    }

    @Test @Order(5) @DisplayName("Order page shows the time it was paid, not last touched")
    void paidAt() {
        db.update("update orders set paid_at='2026-01-02T03:04:05Z', updated_at=now() where id=?", orderId);
        assertTrue(order().path("paidAt").asString().startsWith("2026-01-02T03:04:05"), order().path("paidAt").asString());
    }

    @Test @Order(6) @DisplayName("Settlement sync books each payout once and skips broken rows")
    void settlements() {
        providers.settlements.add(Map.of("id", 77, "status", "success", "total_processed", TOTAL, "total_fees", 150_000, "effective_amount", TOTAL - 150_000));
        providers.settlements.add(Map.of("id", 78, "status", "success", "total_processed", 500, "total_fees", 1, "effective_amount", 500));
        var first = post("/admin/finance/sync-settlements", null, admin).expect(200).body();
        assertEquals("2/1/0/1", "%d/%d/%d/%d".formatted(first.path("scanned").asInt(), first.path("posted").asInt(), first.path("duplicate").asInt(), first.path("skipped").asInt()));
        assertEquals(1, post("/admin/finance/sync-settlements", null, admin).expect(200).body().path("duplicate").asInt());
    }

    @Test @Order(7) @DisplayName("Summary matches the orders, refunds and payouts")
    void summary() {
        var s = get("/admin/finance/summary?all=true", admin).expect(200).body();
        assertEquals(PRICE, s.path("grossProductRevenueKobo").asInt());
        assertEquals(DELIVERY_FEE, s.path("grossShippingRevenueKobo").asInt());
        assertEquals(9_000_000 + DELIVERY_FEE, s.path("cashOutRefundsKobo").asInt());
        assertEquals(1_000_000, s.path("netTotalKobo").asInt());
        assertEquals(0, s.path("paystackClearingBalanceKobo").asInt());
        assertEquals(TOTAL - 150_000 - 9_000_000 - DELIVERY_FEE, s.path("bankAndCashBalanceKobo").asInt());
    }

    @Test @Order(8) @DisplayName("Every journal entry balances")
    void balanced() {
        for (var entry : get("/admin/finance/journal?all=true&limit=200", admin).expect(200).body()) {
            long net = 0;
            for (var line : entry.path("lines")) net += line.path("debitKobo").asLong() - line.path("creditKobo").asLong();
            assertEquals(0, net, entry.toString());
        }
    }

    @Test @Order(9) @DisplayName("Journal filters work and bad ones are refused")
    void filters() {
        assertEquals(2, get("/admin/finance/journal?all=true&kind=order_refund", admin).expect(200).body().size());
        assertEquals(0, get("/admin/finance/journal?from=2020-01-01T00:00:00Z&to=2020-02-01T00:00:00Z", admin).expect(200).body().size());
        get("/admin/finance/journal?from=yesterday", admin).expect(400);
        get("/admin/finance/journal?limit=0", admin).expect(400);
    }

    @Test @Order(10) @DisplayName("Dashboard counts paid and unpaid orders")
    void dashboard() {
        var d = get("/admin/dashboard", admin).expect(200).body();
        assertEquals(1, d.path("awaitingPayment").path("count").asInt());
        assertEquals(2, d.path("recentOrders").size());
    }

    @Test @Order(11) @DisplayName("Paystack refunds book the ledger when processed")
    void paystackRefund() {
        var variant = post("/admin/products", product("paystack-wig", "published", variant("pw-18", PRICE, 5)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var paidOrderId = placed.path("orderId").asString();
        var reference = placed.path("paystackReference").asString();
        webhook("charge.success", "success", reference, TOTAL, 801, null).expect(200);
        var created = post("/admin/finance/refunds", map("orderId", paidOrderId, "shippingRefundKobo", DELIVERY_FEE, "method", "PAYSTACK"), admin)
                .expect(201).body();
        assertEquals(2, get("/admin/finance/journal?all=true&kind=order_refund", admin).expect(200).body().size());
        signedWebhook(map("event", "refund.processed", "data", map("id", Long.parseLong(created.path("paystackRefundId").asString()),
                "status", "processed", "amount", DELIVERY_FEE, "transaction", map("reference", reference)))).expect(200);
        assertEquals(3, get("/admin/finance/journal?all=true&kind=order_refund", admin).expect(200).body().size());
        assertEquals((long) DELIVERY_FEE, providers.refundsIssued.get(0).get("amount"));
    }

    @Test @Order(12) @DisplayName("A 10% Paystack restocking refund sends 90% of product to Paystack")
    void paystackRestocking() {
        var variant = post("/admin/products", product("restock-wig", "published", variant("rs-18", PRICE, 5)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var paidOrderId = placed.path("orderId").asString();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), TOTAL, 802, null).expect(200);
        post("/admin/finance/refunds", map("orderId", paidOrderId, "productDeductionPercent", 10, "shippingRefundKobo", 0,
                "method", "PAYSTACK"), admin).expect(201);
        assertEquals(9_000_000, (long) providers.refundsIssued.get(providers.refundsIssued.size() - 1).get("amount"));
    }

    @Test @Order(13) @DisplayName("Repeated Paystack webhook events are ignored")
    void duplicateRefundWebhook() {
        var variant = post("/admin/products", product("dup-wig", "published", variant("dw-18", PRICE, 5)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var reference = placed.path("paystackReference").asString();
        webhook("charge.success", "success", reference, TOTAL, 803, null).expect(200);
        var created = post("/admin/finance/refunds", map("orderId", placed.path("orderId").asString(), "productRefundKobo", 1_000_000,
                "method", "PAYSTACK"), admin).expect(201).body();
        var payload = map("event", "refund.processed", "data", map("id", Long.parseLong(created.path("paystackRefundId").asString()),
                "status", "processed", "amount", 1_000_000, "transaction", map("reference", reference)));
        int journalsBefore = get("/admin/finance/journal?all=true&kind=order_refund", admin).expect(200).body().size();
        signedWebhook(payload).expect(200);
        signedWebhook(payload).expect(200);
        assertEquals(journalsBefore + 1, get("/admin/finance/journal?all=true&kind=order_refund", admin).expect(200).body().size());
    }
}
