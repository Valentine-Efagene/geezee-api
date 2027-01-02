package com.geezee.api.e2e.refundwebhooks;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.e2e.support.FakeProviders.RefundMode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

/** Payloads follow github.com/PaystackOSS/doc-code-snippets, src/doc/payments/refunds/events. */
@ApiJourney(title = "Paystack refunds", purpose = "Each Paystack refund is sent once, ends in the state Paystack reports, and reaches the ledger only when the money has left.")
class RefundWebhooksE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private String admin, variant;
    private long nextTransaction = 5_000;

    private record Paid(String id, String reference, long transaction) {}

    @BeforeAll
    void shop() {
        admin = adminToken();
        variant = post("/admin/products", product("refund-wig", "published", variant("rw-18", PRICE, 100)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
    }

    @BeforeEach
    void healthy() {
        clearRateLimits();
        providers.refundMode = RefundMode.OK;
        providers.refundListDown = false;
    }

    private Paid paidOrder() {
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var paid = new Paid(placed.path("orderId").asString(), placed.path("paystackReference").asString(), nextTransaction++);
        webhook("charge.success", "success", paid.reference(), TOTAL, paid.transaction(), null).expect(200);
        return paid;
    }
    private Response refund(Paid order, Object... fields) {
        return post("/admin/finance/refunds", with(map("orderId", order.id(), "method", "PAYSTACK"), fields), admin);
    }
    /** As documented: no refund id, and the amount as text. */
    private Response event(String status, Paid order, long amount) {
        return signedWebhook(map("event", "refund." + status, "data", map("status", status, "transaction_reference", order.reference(),
                "refund_reference", null, "amount", Long.toString(amount), "currency", "NGN", "processor", "instant-transfer",
                "integration", 412829, "domain", "live")));
    }
    private void atPaystack(Object id, String status) {
        providers.refundsIssued.stream().filter(r -> r.get("id").toString().equals(id.toString())).findFirst().orElseThrow().put("status", status);
    }
    private long issuedFor(Paid order) {
        return providers.refundsIssued.stream().filter(r -> r.get("transaction").toString().equals("" + order.transaction())).count();
    }
    private List<Map<String, Object>> rows(Paid order) {
        return db.queryForList("select id,status::text status,journal_entry_id,paystack_refund_id,paystack_error,net_refund_kobo,"
                + "product_refund_kobo+shipping_refund_kobo booked,note from order_refunds where order_id=? order by created_at", order.id());
    }
    private long journals(Paid order) {
        return db.queryForObject("select count(*) from journal_entries where kind='order_refund' and metadata->>'orderId'=?", Long.class, order.id());
    }
    private boolean toDeliver(Paid order) {
        for (var row : get("/admin/deliveries", admin).expect(200).body()) if (row.path("orderId").asString().equals(order.id())) return true;
        return false;
    }
    private String refundStatus(Paid order) { return get("/admin/orders/" + order.id(), admin).expect(200).body().path("refundStatus").asString(); }

    @Test @Order(1) @DisplayName("Paystack's documented refund.processed event books the refund once, however often it is sent")
    void documentedProcessed() {
        var order = paidOrder();
        var created = refund(order, "productDeductionPercent", 10).expect(201).body();
        assertEquals("pending", created.path("status").asString());
        assertEquals(0, journals(order));
        providers.mails.clear();
        atPaystack(created.path("paystackRefundId").asString(), "processed");
        event("processed", order, 9_000_000).expect(200);
        event("processed", order, 9_000_000).expect(200);
        assertEquals(1, rows(order).size());
        assertEquals("processed", rows(order).get(0).get("status"));
        assertNotNull(rows(order).get(0).get("journal_entry_id"));
        assertEquals(1, journals(order));
        assertEquals(1, providers.mails.size());
        assertEquals("partial_refund", refundStatus(order));
    }

    @Test @Order(2) @DisplayName("A failed refund books nothing and allows another")
    void failed() {
        var order = paidOrder();
        var created = refund(order, "productRefundKobo", 500_000).expect(201).body();
        atPaystack(created.path("paystackRefundId").asString(), "failed");
        event("failed", order, 500_000).expect(200);
        assertEquals("failed", rows(order).get(0).get("status"));
        assertEquals(0, journals(order));
        refund(order, "productRefundKobo", 500_000).expect(201);
    }

    @Test @Order(3) @DisplayName("A refund Paystack refuses is kept as failed, with the reason")
    void refused() {
        var order = paidOrder();
        providers.refundMode = RefundMode.REJECT;
        assertEquals("Paystack refused the refund", refund(order, "productRefundKobo", 500_000).expect(400).message());
        assertEquals("failed", rows(order).get(0).get("status"));
        assertEquals("Paystack refused the refund", rows(order).get(0).get("paystack_error"));
    }

    @Test @Order(4) @DisplayName("When Paystack accepts a refund but its answer is lost, the refund is found and not sent twice")
    void answerLost() {
        var order = paidOrder();
        providers.refundMode = RefundMode.ANSWER_LOST;
        var created = refund(order, "productRefundKobo", 500_000).expect(201).body();
        assertEquals("pending", created.path("status").asString());
        assertFalse(created.path("paystackRefundId").asString("").isBlank());
        providers.refundMode = RefundMode.OK;
        refund(order, "productRefundKobo", 500_000).expect(400);
        assertEquals(1, issuedFor(order));
        assertEquals(created.path("refundId").asString(), providers.refundsIssued.get(providers.refundsIssued.size() - 1).get("reference"));
    }

    @Test @Order(5) @DisplayName("A refund Paystack never received blocks another only until that is certain")
    void neverReceived() {
        var order = paidOrder();
        providers.refundMode = RefundMode.DOWN;
        assertEquals("pending", refund(order, "productRefundKobo", 500_000).expect(201).body().path("status").asString());
        providers.refundMode = RefundMode.OK;
        refund(order, "productRefundKobo", 500_000).expect(400);
        db.update("update order_refunds set created_at=now()-interval '5 minutes' where order_id=?", order.id());
        providers.refundListDown = true;
        refund(order, "productRefundKobo", 500_000).expect(502);
        providers.refundListDown = false;
        refund(order, "productRefundKobo", 500_000).expect(201);
        assertEquals(1, issuedFor(order));
        assertEquals("failed", rows(order).get(0).get("status"));
    }

    @Test @Order(6) @DisplayName("A refund that needs attention blocks a second one, and can still complete")
    void needsAttention() {
        var order = paidOrder();
        var created = refund(order, "productRefundKobo", 500_000).expect(201).body();
        var id = created.path("paystackRefundId").asString();
        signedWebhook(map("event", "refund.needs-attention", "data", map("status", "needs-attention", "id", id,
                "transaction_reference", order.reference(), "refund_reference", "TRF_7jn17u9vkqm91efk", "amount", 500_000))).expect(200);
        assertEquals("needs_attention", rows(order).get(0).get("status"));
        refund(order, "productRefundKobo", 500_000).expect(400);
        refund(order, "productRefundKobo", 500_000, "method", "MANUAL_TRANSFER").expect(400);
        atPaystack(id, "processed");
        event("processed", order, 500_000).expect(200);
        event("needs-attention", order, 500_000).expect(200);
        event("pending", order, 500_000).expect(200);
        assertEquals("processed", rows(order).get(0).get("status"));
    }

    @Test @Order(7) @DisplayName("A dashboard refund for the same amount is not mistaken for ours")
    void sameAmountFromDashboard() {
        var order = paidOrder();
        var ours = refund(order, "productRefundKobo", 500_000).expect(201).body();
        providers.dashboardRefund(order.transaction(), 500_000, "processed");
        event("processed", order, 500_000).expect(200);
        var rows = rows(order);
        assertEquals(2, rows.size());
        assertEquals(ours.path("refundId").asString(), rows.get(0).get("id"));
        assertEquals("pending", rows.get(0).get("status"));
        assertEquals("processed", rows.get(1).get("status"));
        assertEquals(1, journals(order));
    }

    @Test @Order(8) @DisplayName("Dashboard refunds are recorded, but never beyond what is left on the order")
    void dashboardOverRemainder() {
        var order = paidOrder();
        refund(order, "productRefundKobo", PRICE, "method", "MANUAL_TRANSFER").expect(201);
        providers.dashboardRefund(order.transaction(), 1_000_000, "processed");
        event("processed", order, 1_000_000).expect(200);
        event("processed", order, 1_000_000).expect(200);
        var rows = rows(order);
        assertEquals(2, rows.size());
        assertEquals(DELIVERY_FEE, ((Number) rows.get(1).get("booked")).intValue());
        assertEquals(1_000_000, rows.get(1).get("net_refund_kobo"));
        assertTrue(rows.get(1).get("note").toString().contains("₦6500.00 more"), rows.get(1).get("note").toString());
        assertEquals("refunded", refundStatus(order));
        providers.dashboardRefund(order.transaction(), 200, "processed");
        event("processed", order, 200).expect(200);
        assertEquals(2, journals(order));
    }

    @Test @Order(9) @DisplayName("An event we cannot settle yet is refused, so Paystack sends it again")
    void retried() {
        var order = paidOrder();
        var created = refund(order, "productRefundKobo", 500_000).expect(201).body();
        providers.refundListDown = true;
        event("processed", order, 500_000).expect(502);
        providers.refundListDown = false;
        event("processed", order, 500_000).expect(503);
        assertEquals("pending", rows(order).get(0).get("status"));
        atPaystack(created.path("paystackRefundId").asString(), "processed");
        event("processed", order, 500_000).expect(200);
        assertEquals("processed", rows(order).get(0).get("status"));
    }

    @Test @Order(10) @DisplayName("Returning an accidental second payment does not count as refunding the order")
    void extraPaymentReturned() {
        var order = paidOrder();
        providers.transactions.put(order.reference(), new com.geezee.api.e2e.support.FakeProviders.Transaction("success", TOTAL, 999_001));
        providers.dashboardRefund(999_001, TOTAL, "processed");
        event("processed", order, TOTAL).expect(200);
        assertEquals(0, rows(order).size());
        assertEquals("paid", refundStatus(order));
    }

    @Test @Order(11) @DisplayName("A payment event that fails part-way works when Paystack sends it again")
    void chargeRetried() {
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var id = placed.path("orderId").asString();
        db.update("update ledger_accounts set is_active=false where code='1100'");
        try {
            assertTrue(webhook("charge.success", "success", placed.path("paystackReference").asString(), TOTAL, 7_001, null).status() >= 400);
        } finally { db.update("update ledger_accounts set is_active=true where code='1100'"); }
        assertEquals("placed", orderStatus(id));
        webhook("charge.success", "success", placed.path("paystackReference").asString(), TOTAL, 7_001, null).expect(200);
        assertEquals("paid", orderStatus(id));
    }

    @Test @Order(12) @DisplayName("An order leaves the delivery queue only when its full refund has gone through")
    void deliveryQueue() {
        var order = paidOrder();
        var first = refund(order, "productRefundKobo", PRICE, "shippingRefundKobo", DELIVERY_FEE).expect(201).body();
        assertTrue(toDeliver(order));
        atPaystack(first.path("paystackRefundId").asString(), "failed");
        event("failed", order, TOTAL).expect(200);
        assertTrue(toDeliver(order));
        var second = refund(order, "productRefundKobo", PRICE, "shippingRefundKobo", DELIVERY_FEE).expect(201).body();
        atPaystack(second.path("paystackRefundId").asString(), "processed");
        event("processed", order, TOTAL).expect(200);
        assertFalse(toDeliver(order));
        assertEquals("refunded", refundStatus(order));
    }
}
