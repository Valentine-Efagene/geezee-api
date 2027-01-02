package com.geezee.api.e2e.moneystory;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;

/** The first live orders: two of ₦100, then ₦90 of the second sent back with ₦10 kept as restocking. */
@ApiJourney(title = "One money story", purpose = "The overview, the summary, the daily chart, the refunds and the order all give the same figures.")
class MoneyStoryE2eTest extends ApiE2eTest {
    private static final int PAID = 10_000, REFUND = 9_000, KEPT = 1_000, FEE = 150;
    private String admin, variant, orderId, reference, refundId;

    private JsonNode read(String path) { return get(path, admin).expect(200).body(); }
    private JsonNode summary() { return read("/admin/finance/summary?all=true"); }
    private JsonNode today() { return read("/admin/finance/daily-revenue").get(6); }
    private JsonNode order() { return read("/admin/orders/" + orderId); }

    private void buy(long transaction, Integer fee) {
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        orderId = placed.path("orderId").asString();
        reference = placed.path("paystackReference").asString();
        signedWebhook(map("event", "charge.success", "data", map("id", transaction, "status", "success", "reference", reference,
                "amount", PAID, "fees", fee))).expect(200);
    }
    private String refund(int amount, Object... choice) {
        var refund = post("/admin/finance/refunds", with(map("orderId", orderId, "method", "PAYSTACK"), choice), admin).expect(201).body();
        signedWebhook(map("event", "refund.processed", "data", map("id", Long.parseLong(refund.path("paystackRefundId").asString()),
                "status", "processed", "amount", amount, "transaction", map("reference", reference)))).expect(200);
        return refund.path("refundId").asString();
    }
    private void kept(int kobo) {
        assertEquals(kobo, summary().path("restockingKeptKobo").asInt(), "summary");
        assertEquals(kobo, total(read("/admin/finance/refunds?all=true")), "refunds list");
        assertEquals(kobo, total(order().path("refunds")), "order");
        assertEquals(kobo, read("/admin/orders").get(0).path("restockingKeptKobo").asInt(), "orders list");
    }
    private static int total(JsonNode refunds) {
        return StreamSupport.stream(refunds.spliterator(), false).mapToInt(r -> r.path("restockingKeptKobo").asInt()).sum();
    }

    @Test @Order(1) @DisplayName("₦200 collected and ₦90 refunded today is ₦110 on the overview, the summary and the chart")
    void sameNetRevenue() {
        admin = adminToken();
        db.update("update shop_settings set default_delivery_fee_kobo=0");
        variant = post("/admin/products", product("test-wig", "published", variant("tw-18", PAID, 50)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        buy(1, null);
        assertTrue(order().path("paystackFeeKobo").isNull());
        buy(2, FEE);
        assertEquals(FEE, order().path("paystackFeeKobo").asInt());
        refundId = refund(REFUND, "productDeductionPercent", 10);
        assertEquals(2 * PAID - REFUND, summary().path("netTotalKobo").asInt());
        for (var day : List.of(today(), read("/admin/dashboard").path("today"))) {
            assertEquals(2 * PAID - REFUND, day.path("netRevenueKobo").asInt());
            assertEquals(2 * PAID, day.path("collectedKobo").asInt());
            assertEquals(REFUND, day.path("refundsKobo").asInt());
        }
        assertEquals(2, read("/admin/dashboard").path("today").path("paidOrderCount").asInt());
    }

    @Test @Order(2) @DisplayName("What is left after fees is what Paystack holds plus what is in the bank")
    void whereItIs() {
        var s = summary();
        assertEquals(2 * PAID - REFUND - FEE, s.path("netAfterFeesKobo").asInt());
        assertEquals(s.path("netAfterFeesKobo").asInt(), s.path("paystackClearingBalanceKobo").asInt() + s.path("bankAndCashBalanceKobo").asInt());
    }

    @Test @Order(3) @DisplayName("The order's journal includes the correction of its refund, and no other order's does")
    void correction() throws Exception {
        db.update("""
                update journal_lines set account_id=(select id from ledger_accounts where code='1200')
                where credit_kobo>0 and entry_id=(select id from journal_entries where reference=?)
                """, "order-refund:" + refundId);
        db.execute(new ClassPathResource("db/migration/V33__paystack_refunds_from_clearing.sql").getContentAsString(StandardCharsets.UTF_8));
        var references = order().path("journal").findValuesAsString("reference");
        assertEquals(4, references.size(), references.toString());
        assertTrue(references.contains("refund-correction:" + refundId), references.toString());
        assertEquals(2 * PAID - REFUND, today().path("netRevenueKobo").asInt());
        var other = db.queryForObject("select id from orders where id<>?", String.class, orderId);
        assertEquals(1, read("/admin/orders/" + other).path("journal").size());
    }

    @Test @Order(4) @DisplayName("The ₦10 kept shows everywhere, and shrinks to nothing as it is refunded too")
    void restocking() {
        kept(KEPT);
        refund(400, "productRefundKobo", 400);
        kept(600);
        // Keeping half of what is left replaces the first amount. It is not added to it.
        refund(300, "productDeductionPercent", 50);
        kept(300);
        refund(300, "productRefundKobo", 300);
        kept(0);
        assertEquals(PAID, summary().path("netTotalKobo").asInt());
    }

    @Test @Order(5) @DisplayName("A refund sent but not finished keeps nothing yet, and changes no revenue")
    void waiting() {
        buy(3, FEE);
        post("/admin/finance/refunds", map("orderId", orderId, "productDeductionPercent", 10, "method", "PAYSTACK"), admin).expect(201);
        kept(0);
        assertEquals(2 * PAID, today().path("netRevenueKobo").asInt());
        assertTrue(order().path("refunds").get(0).path("processedAt").isNull());
    }

    @Test @Order(6) @DisplayName("A refund counts on the Lagos day it was processed, even when that day ends below zero")
    void onTheRightDay() {
        db.update("delete from order_refunds where status<>'processed'");
        // Midnight in Lagos is 23:00 UTC.
        var midnight = "(date_trunc('day',now() at time zone 'Africa/Lagos') at time zone 'Africa/Lagos')";
        db.update("update journal_entries set posted_at=" + midnight + "-interval '2 days 1 second' where kind='order_payment'");
        db.update("update journal_entries set posted_at=" + midnight + "-interval '2 days' where kind='order_refund'");
        var days = read("/admin/finance/daily-revenue");
        assertEquals(7, days.size());
        assertEquals(3 * PAID, days.get(3).path("netRevenueKobo").asInt());
        assertEquals(-PAID, days.get(4).path("netRevenueKobo").asInt());
        assertEquals(0, today().path("netRevenueKobo").asInt());
        assertEquals(0, read("/admin/dashboard").path("today").path("netRevenueKobo").asInt());
        // The refunds were sent today, but the summary, the list and the chart all go by when they were booked.
        var from = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lagos")).atStartOfDay(java.time.ZoneId.of("Africa/Lagos")).toInstant();
        assertEquals(0, read("/admin/finance/summary?from=" + from).path("refundCount").asInt());
        assertEquals(0, read("/admin/finance/refunds?from=" + from).size());
    }

    @Test @Order(7) @DisplayName("Half of a ₦1,000 wig is money held for the customer, and becomes revenue once the other half is paid")
    void partPaid() {
        int price = 100_000, before = summary().path("netTotalKobo").asInt();
        var wig = post("/admin/products", product("part-wig", "published", variant("pw-18", price, 5)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        var plan = post("/admin/payment-plans", map("name", "Halves", "kind", "installment", "active", true, "allProducts", true, "graceDays", 7,
                "cancellationFeeBps", 0, "steps", List.of(map("percentBps", 5000, "daysAfter", 0), map("percentBps", 5000, "daysAfter", 30))), admin)
                .expect(201).body().path("id").asString();
        var placed = post("/checkout", with(order(wig, 1), "planId", plan)).expect(201).body();
        payHalf(placed, 11);
        assertEquals(before, summary().path("netTotalKobo").asInt());
        assertEquals(0, today().path("netRevenueKobo").asInt());
        assertEquals(price / 2, summary().path("depositsHeldKobo").asInt());
        balances();
        payHalf(placed, 12);
        assertEquals(before + price, summary().path("netTotalKobo").asInt());
        assertEquals(price, today().path("netRevenueKobo").asInt());
        assertEquals(price, read("/admin/dashboard").path("today").path("netRevenueKobo").asInt());
        assertEquals(0, summary().path("depositsHeldKobo").asInt());
        balances();
    }

    private void payHalf(JsonNode placed, long transaction) {
        var id = placed.path("orderId").asString();
        post("/orders/" + id + "/payment", map("paymentAccessToken", placed.path("paymentAccessToken").asString())).expect(201);
        signedWebhook(map("event", "charge.success", "data", map("id", transaction, "status", "success", "amount", 50_000, "fees", FEE,
                "reference", db.queryForObject("select paystack_reference from orders where id=?", String.class, id)))).expect(200);
    }

    /** What Paystack and the bank hold is what the shop made plus what it holds for customers. */
    private void balances() {
        var s = summary();
        assertEquals(s.path("netAfterFeesKobo").asInt() + s.path("depositsHeldKobo").asInt(),
                s.path("paystackClearingBalanceKobo").asInt() + s.path("bankAndCashBalanceKobo").asInt());
    }

    @Test @Order(8) @DisplayName("Only an admin can read the daily figures")
    void adminOnly() { get("/admin/finance/daily-revenue").expect(401); }
}
