package com.geezee.api.e2e.installmentcancellation;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.e2e.support.FakeProviders.RefundMode;
import java.util.List;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Cancelling an installment order", purpose = "Each payment goes back to the card it came from, less the plan's fee when the customer is the one who stopped. A late payment never brings the order back.")
class InstallmentCancellationE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000;
    private String admin, wig, plan;
    private long transaction = 200;
    private record Placed(String id, String token) {}

    private String reference(String id) { return db.queryForObject("select paystack_reference from orders where id=?", String.class, id); }
    private JsonNode admin(String id) { return get("/admin/orders/" + id, admin).expect(200).body(); }
    private void open(Placed o) { post("/orders/" + o.id() + "/payment", map("paymentAccessToken", o.token())).expect(201); }
    private void settle(Placed o) {
        webhook("charge.success", "success", reference(o.id()), providers.initialized.get(reference(o.id())).path("amount").asLong(), ++transaction, o.id()).expect(200);
    }
    /** An order with this many payments made: ₦40,000, then ₦30,000. */
    private Placed paid(int payments) {
        clearRateLimits();
        var placed = post("/checkout", with(order(wig, 1), "planId", plan, "pickup", true, "delivery", null)).expect(201).body();
        var o = new Placed(placed.path("orderId").asText(), placed.path("paymentAccessToken").asText());
        for (int i = 0; i < payments; i++) { open(o); settle(o); }
        return o;
    }
    private void processRefunds(String id) {
        for (var row : providers.refundsIssued) {
            if (!"pending".equals(row.get("status"))) continue;
            row.put("status", "processed");
            signedWebhook(map("event", "refund.processed", "data", map("id", row.get("id"), "status", "processed"))).expect(200);
        }
    }
    private long deposits(String id) {
        return db.queryForObject("""
                select coalesce(sum(l.credit_kobo-l.debit_kobo),0) from journal_lines l join ledger_accounts a on a.id=l.account_id
                join journal_entries j on j.id=l.entry_id where a.code='2100' and j.metadata->>'orderId'=?""", Long.class, id);
    }

    @Test @Order(1) @DisplayName("Before deciding, the shop sees what it keeps and what goes back")
    void customerCancels() {
        admin = adminToken();
        put("/admin/settings/checkout", map("pickupAddress", "5 Allen Avenue, Ikeja"), admin);
        db.update("update shop_settings set pickup_address='5 Allen Avenue, Ikeja'");
        plan = post("/admin/payment-plans", map("name", "3 months", "kind", "installment", "active", true, "allProducts", true, "graceDays", 7,
                "cancellationFeeBps", 1000, "steps", List.of(map("percentBps", 4000, "daysAfter", 0), map("percentBps", 3000, "daysAfter", 30),
                        map("percentBps", 3000, "daysAfter", 60))), admin).expect(201).body().path("id").asText();
        wig = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 20)), admin).expect(201).body().path("variants").get(0).path("id").asText();
        var o = paid(2);
        assertEquals(0, admin(o.id()).path("cancellationTerms").path("feeKobo").asInt(), "the shop's own choice costs the customer nothing");
        post("/orders/" + o.id() + "/cancel", map("paymentAccessToken", o.token(), "reason", "Changed my mind")).expect(200);
        assertEquals(700_000, admin(o.id()).path("cancellationTerms").path("feeKobo").asInt());
        assertEquals(6_300_000, admin(o.id()).path("cancellationTerms").path("refundKobo").asInt());
        post("/orders/" + o.id() + "/payment", map("paymentAccessToken", o.token())).expect(409);
        int before = stock(wig);
        post("/admin/orders/" + o.id() + "/cancellation", map("approve", true), admin).expect(200);
        assertEquals("cancelled", orderStatus(o.id()));
        assertEquals(before + 1, stock(wig));
        // The newest payment first, and only as much as it was for.
        assertEquals("3000000,3300000", providers.refundsIssued.get(0).get("amount") + "," + providers.refundsIssued.get(1).get("amount"));
        assertNotEquals(providers.refundsIssued.get(0).get("transaction"), providers.refundsIssued.get(1).get("transaction"));
        processRefunds(o.id());
        assertEquals(0, deposits(o.id()));
        var s = get("/admin/finance/summary?all=true", admin).expect(200).body();
        assertEquals(700_000, s.path("cancellationFeesKobo").asInt());
        assertEquals(0, s.path("depositsHeldKobo").asInt());
        assertEquals(0, s.path("grossProductRevenueKobo").asInt());
        assertEquals(700_000, s.path("paystackClearingBalanceKobo").asInt());
        assertTrue(providers.mails.stream().anyMatch(m -> m.text().contains("Your refund of ₦63,000 is on its way, after a cancellation fee of ₦7,000")));
        assertEquals(6_300_000, post("/orders/view", map("reference", o.id(), "paymentAccessToken", o.token())).expect(200).body().path("refundedKobo").asInt());
    }

    @Test @Order(2) @DisplayName("When the shop cancels, everything goes back")
    void shopCancels() {
        var o = paid(1);
        providers.refundsIssued.clear();
        post("/admin/orders/" + o.id() + "/cancel", map("reason", "Damaged in store"), admin).expect(200);
        assertEquals(4_000_000L, providers.refundsIssued.get(0).get("amount"));
        assertEquals("cancelled", orderStatus(o.id()));
    }

    @Test @Order(3) @DisplayName("Someone too late to pay is charged the fee when the shop cancels")
    void lapsed() {
        var o = paid(1);
        db.update("update order_installments set due_on=due_on-38 where order_id=? and position=2", o.id());
        assertEquals(400_000, admin(o.id()).path("cancellationTerms").path("feeKobo").asInt());
        providers.refundsIssued.clear();
        post("/admin/orders/" + o.id() + "/cancel", map("reason", "Stopped paying"), admin).expect(200);
        assertEquals(3_600_000L, providers.refundsIssued.get(0).get("amount"));
    }

    @Test @Order(4) @DisplayName("If Paystack refuses, nothing changes and the customer can go on paying")
    void refused() {
        var o = paid(2);
        providers.refundMode = RefundMode.REJECT;
        post("/admin/orders/" + o.id() + "/cancel", map("reason", "Damaged"), admin).expect(400);
        assertEquals("part_paid", orderStatus(o.id()));
        providers.refundMode = RefundMode.OK;
        open(o);
        settle(o);
        assertEquals("paid", orderStatus(o.id()));
        // Three payments, so a refund of the whole order is split between them.
        providers.refundsIssued.clear();
        post("/admin/finance/refunds", map("orderId", o.id(), "productRefundKobo", 7_000_000), admin).expect(201);
        assertEquals(List.of(3_000_000L, 3_000_000L, 1_000_000L), providers.refundsIssued.stream().map(r -> r.get("amount")).toList());
        processRefunds(o.id());
        assertEquals(3_000_000, admin(o.id()).path("refundCaps").path("productRemainingKobo").asInt());
    }

    @Test @Order(5) @DisplayName("If only one of two refunds goes through, the shop sends just the other one")
    void half() {
        var o = paid(2);
        providers.refundsIssued.clear();
        providers.refuseRefundsAfter = 1;
        post("/admin/orders/" + o.id() + "/cancel", map("reason", "Damaged"), admin).expect(409);
        providers.refuseRefundsAfter = -1;
        assertEquals("part_paid", orderStatus(o.id()));
        post("/orders/" + o.id() + "/payment", map("paymentAccessToken", o.token())).expect(409);
        post("/admin/orders/" + o.id() + "/cancellation", map("approve", false), admin).expect(409);
        post("/admin/orders/" + o.id() + "/cancellation", map("approve", true), admin).expect(200);
        assertEquals(List.of(3_000_000L, 4_000_000L), providers.refundsIssued.stream().map(r -> r.get("amount")).toList());
        assertEquals("cancelled", orderStatus(o.id()));
        processRefunds(o.id());
        assertEquals(0, deposits(o.id()));
    }

    @Test @Order(6) @DisplayName("A payment that arrives after cancelling is sent back, and does not bring the order back")
    void latePayment() {
        var o = paid(1);
        open(o);
        post("/admin/orders/" + o.id() + "/cancel", map("reason", "Damaged"), admin).expect(200);
        processRefunds(o.id());
        int stock = stock(wig);
        settle(o);
        assertEquals("cancelled", orderStatus(o.id()));
        assertEquals(1, get("/admin/dashboard", admin).expect(200).body().path("cancellationRequests").size());
        post("/admin/orders/" + o.id() + "/cancellation", map("approve", false), admin).expect(409);
        providers.refundsIssued.clear();
        post("/admin/orders/" + o.id() + "/cancellation", map("approve", true), admin).expect(200);
        assertEquals(List.of(3_000_000L), providers.refundsIssued.stream().map(r -> r.get("amount")).toList());
        assertEquals(stock, stock(wig), "the wig was already back on sale");
        processRefunds(o.id());
        assertEquals(0, deposits(o.id()));
    }

    @Test @Order(7) @DisplayName("A refund started on Paystack's site is booked against the payment it was for")
    void dashboardRefund() {
        var o = paid(2);
        long first = db.queryForObject("select paystack_transaction_id from order_payments where order_id=? and amount_kobo=4000000", Long.class, o.id());
        String ref = db.queryForObject("select reference from order_payments where paystack_transaction_id=?", String.class, String.valueOf(first));
        providers.dashboardRefund(first, 4_000_000, "processed");
        signedWebhook(map("event", "refund.processed", "data", map("status", "processed", "transaction_reference", ref, "amount", 4_000_000))).expect(200);
        assertEquals(3_000_000, deposits(o.id()));
        post("/orders/" + o.id() + "/payment", map("paymentAccessToken", o.token())).expect(409);
        post("/admin/orders/" + o.id() + "/cancel", map("reason", "Refunded"), admin).expect(200);
        processRefunds(o.id());
        assertEquals(0, deposits(o.id()));
    }

    @Test @Order(8) @DisplayName("Every journal entry balances")
    void balanced() {
        assertEquals(0, db.queryForObject("select count(*) from (select 1 from journal_lines group by entry_id having sum(debit_kobo)<>sum(credit_kobo)) x", Integer.class));
    }
}
