package com.geezee.api.e2e.refundsettlements;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;

/** The first live orders: two of ₦100, then ₦90 of the second sent back with ₦10 kept as restocking. */
@ApiJourney(title = "Refunds inside payouts", purpose = "Paystack takes refunds out of what it owes the shop, so clearing returns to zero and the bank matches what was paid out.")
class RefundSettlementsE2eTest extends ApiE2eTest {
    private static final int PAID = 10_000, REFUND = 9_000, FEES = 300, PAYOUT = 2 * PAID - REFUND - FEES;
    private String admin, variant, refundedOrder, refundedReference, refundId;

    private String[] buy(long transaction) {
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        var reference = placed.path("paystackReference").asString();
        webhook("charge.success", "success", reference, PAID, transaction, null).expect(200);
        return new String[] {placed.path("orderId").asString(), reference};
    }
    private void balances(int clearing, int bank) {
        var s = get("/admin/finance/summary?all=true", admin).expect(200).body();
        assertEquals("clearing " + clearing + ", bank " + bank, "clearing " + s.path("paystackClearingBalanceKobo").asInt()
                + ", bank " + s.path("bankAndCashBalanceKobo").asInt());
    }
    private void sync(int posted, int duplicate, int skipped) {
        var r = post("/admin/finance/sync-settlements", null, admin).expect(200).body();
        assertEquals("%d posted, %d duplicate, %d skipped".formatted(posted, duplicate, skipped), "%d posted, %d duplicate, %d skipped"
                .formatted(r.path("posted").asInt(), r.path("duplicate").asInt(), r.path("skipped").asInt()));
    }
    /** Newest first, as Paystack lists them. */
    private void payout(int id, int processed, int fees, int effective, Object deductions) {
        providers.settlements.add(0, map("id", id, "status", "success", "total_amount", processed - fees, "effective_amount", effective,
                "total_fees", fees, "total_processed", processed, "deductions", deductions));
    }
    private String entry(String reference) {
        return db.queryForList("""
                select a.code||' '||l.debit_kobo||' '||l.credit_kobo from journal_lines l join journal_entries j on j.id=l.entry_id
                join ledger_accounts a on a.id=l.account_id where j.reference=? order by a.code
                """, String.class, reference).toString();
    }
    private void correct() {
        try {
            db.execute(new ClassPathResource("db/migration/V33__paystack_refunds_from_clearing.sql").getContentAsString(StandardCharsets.UTF_8));
        } catch (java.io.IOException ex) { throw new AssertionError(ex); }
    }

    @Test @Order(1) @DisplayName("A processed Paystack refund comes off clearing and leaves the bank alone")
    void refund() {
        admin = adminToken();
        db.update("update shop_settings set default_delivery_fee_kobo=0");
        variant = post("/admin/products", product("test-wig", "published", variant("tw-18", PAID, 50)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        buy(1);
        var second = buy(2);
        refundedOrder = second[0];
        refundedReference = second[1];
        balances(2 * PAID, 0);
        var refund = post("/admin/finance/refunds", map("orderId", refundedOrder, "productDeductionPercent", 10, "method", "PAYSTACK"), admin)
                .expect(201).body();
        refundId = refund.path("refundId").asString();
        balances(2 * PAID, 0);
        signedWebhook(map("event", "refund.processed", "data", map("id", Long.parseLong(refund.path("paystackRefundId").asString()),
                "status", "processed", "amount", REFUND, "transaction", map("reference", refundedReference)))).expect(200);
        assertEquals("[1100 0 9000, 4900 9000 0]", entry("order-refund:" + refundId));
        balances(2 * PAID - REFUND, 0);
    }

    @Test @Order(2) @DisplayName("An earlier refund booked to the bank is corrected once, and its entry is not touched")
    void correction() {
        // As the live entry was written before this change.
        db.update("""
                update journal_lines set account_id=(select id from ledger_accounts where code='1200')
                where credit_kobo>0 and entry_id=(select id from journal_entries where reference=?)
                """, "order-refund:" + refundId);
        balances(2 * PAID, -REFUND);
        correct();
        correct();
        assertEquals("[1200 0 9000, 4900 9000 0]", entry("order-refund:" + refundId));
        assertEquals("[1100 0 9000, 1200 9000 0]", entry("refund-correction:" + refundId));
        assertEquals(1, get("/admin/finance/journal?all=true&kind=ledger_adjustment", admin).expect(200).body().size());
        balances(2 * PAID - REFUND, 0);
        var summary = get("/admin/finance/summary?all=true", admin).expect(200).body();
        assertEquals(REFUND, summary.path("cashOutRefundsKobo").asInt());
    }

    @Test @Order(3) @DisplayName("The payout that deducts the refund is booked once, clearing ends at zero and the bank matches Paystack")
    void settlement() {
        payout(100, 2 * PAID, FEES, PAYOUT, REFUND);
        sync(1, 0, 0);
        balances(0, PAYOUT);
        assertEquals("[1100 0 11000, 1200 10700 0, 5100 300 0]", entry("paystack-settlement:100"));
        sync(0, 1, 0);
        balances(0, PAYOUT);
    }

    @Test @Order(4) @DisplayName("Refunds that were already booked are corrected only if they were on the bank")
    void nothingLeftToCorrect() {
        var id = refund(3);
        correct();
        assertEquals("[]", entry("refund-correction:" + id));
        payout(101, PAID, 150, 850, null);
        sync(1, 1, 0);
        balances(0, PAYOUT + 850);
    }

    @Test @Order(5) @DisplayName("A gap that no refund explains, and deductions the amounts do not show, are skipped")
    void unexplained() {
        buy(4);
        payout(102, PAID, 150, 5_000, null);
        payout(103, PAID, 150, PAID - 150, Map.of("chargebacks", 500));
        sync(0, 2, 2);
        balances(PAID, PAYOUT + 850);
        providers.settlements.remove(0);
        providers.settlements.remove(0);
    }

    @Test @Order(6) @DisplayName("A payout that deducts a refund before it is confirmed still ends at zero")
    void deductedEarly() {
        var order = buy(5);
        var refund = post("/admin/finance/refunds", map("orderId", order[0], "productRefundKobo", REFUND, "method", "PAYSTACK"), admin).expect(201).body();
        payout(104, 2 * PAID, FEES, PAYOUT, null);
        sync(1, 2, 0);
        balances(REFUND, 2 * PAYOUT + 850);
        finish(refund, order[1], "processed");
        balances(0, 2 * PAYOUT + 850);
    }

    @Test @Order(7) @DisplayName("When a deducted refund fails, the payout that gives the money back is booked too")
    void givenBack() {
        var order = buy(6);
        var refund = post("/admin/finance/refunds", map("orderId", order[0], "productRefundKobo", REFUND, "method", "PAYSTACK"), admin).expect(201).body();
        payout(105, PAID, 150, 850, null);
        buy(7);
        payout(106, PAID, 150, PAID - 150 + REFUND, null);
        finish(refund, order[1], "failed");
        sync(2, 3, 0);
        balances(0, 2 * PAYOUT + 850 + 2 * PAID - FEES);
    }

    @Test @Order(8) @DisplayName("A manual bank transfer still leaves the bank")
    void manual() {
        var order = buy(8);
        var before = get("/admin/finance/summary?all=true", admin).expect(200).body().path("bankAndCashBalanceKobo").asInt();
        post("/admin/finance/refunds", map("orderId", order[0], "productRefundKobo", REFUND, "method", "MANUAL_TRANSFER"), admin).expect(201);
        balances(PAID, before - REFUND);
        correct();
        balances(PAID, before - REFUND);
    }

    private String refund(long transaction) {
        var order = buy(transaction);
        var refund = post("/admin/finance/refunds", map("orderId", order[0], "productRefundKobo", REFUND, "method", "PAYSTACK"), admin).expect(201).body();
        finish(refund, order[1], "processed");
        return refund.path("refundId").asString();
    }
    private void finish(tools.jackson.databind.JsonNode refund, String reference, String status) {
        signedWebhook(map("event", "refund." + status, "data", map("id", Long.parseLong(refund.path("paystackRefundId").asString()),
                "status", status, "amount", REFUND, "transaction", map("reference", reference)))).expect(200);
    }
}
