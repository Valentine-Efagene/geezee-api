package com.geezee.api.e2e.paymentfees;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.e2e.support.FakeProviders.Transaction;
import org.junit.jupiter.api.*;

/** The first live orders: two of ₦100 booked without fees, then ₦90 of the second sent back. The second fee is made up, so they differ. */
@ApiJourney(title = "Paystack fees", purpose = "Each fee Paystack reports is booked once: with the payment, by the catch-up for earlier payments, or with the payout.")
class PaymentFeesE2eTest extends ApiE2eTest {
    private static final int PAID = 10_000, REFUND = 9_000, FEE = 150, OTHER_FEE = 170, FEES = FEE + OTHER_FEE;
    private String admin, variant;
    private String[] first, second;

    private String[] place() {
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        return new String[] {placed.path("orderId").asString(), placed.path("paystackReference").asString()};
    }
    private void pay(String[] order, long transaction, Integer fees) {
        signedWebhook(map("event", "charge.success", "data", map("id", transaction, "status", "success", "reference", order[1],
                "amount", PAID, "fees", fees))).expect(200);
    }
    private String[] buy(long transaction, Integer fees) {
        var order = place();
        pay(order, transaction, fees);
        return order;
    }
    private void books(int clearing, int bank, int fees, int missing) {
        var s = get("/admin/finance/summary?all=true", admin).expect(200).body();
        assertEquals("clearing %d, bank %d, fees %d, missing %d".formatted(clearing, bank, fees, missing),
                "clearing %d, bank %d, fees %d, missing %d".formatted(s.path("paystackClearingBalanceKobo").asInt(),
                        s.path("bankAndCashBalanceKobo").asInt(), s.path("paystackFeesKobo").asInt(), s.path("paymentsWithoutFeeCount").asInt()));
        assertEquals(s.path("netTotalKobo").asInt() - fees, s.path("netAfterFeesKobo").asInt());
    }
    private void sync(int feesRecorded, int posted, int duplicate) {
        var r = post("/admin/finance/sync-settlements", null, admin).expect(200).body();
        assertEquals("%d fees, %d posted, %d duplicate, 0 skipped".formatted(feesRecorded, posted, duplicate), "%d fees, %d posted, %d duplicate, %d skipped"
                .formatted(r.path("feesRecorded").asInt(), r.path("posted").asInt(), r.path("duplicate").asInt(), r.path("skipped").asInt()));
    }
    private void payout(int id, int processed, int fees, int refunds) {
        providers.settlements.add(0, map("id", id, "status", "success", "total_amount", processed - fees, "effective_amount", processed - fees - refunds,
                "total_fees", fees, "total_processed", processed, "deductions", refunds == 0 ? null : refunds));
    }
    private String entry(String reference) {
        return db.queryForList("""
                select a.code||' '||l.debit_kobo||' '||l.credit_kobo from journal_lines l join journal_entries j on j.id=l.entry_id
                join ledger_accounts a on a.id=l.account_id where j.reference=? order by a.code
                """, String.class, reference).toString();
    }

    @Test @Order(1) @DisplayName("Payments booked without a fee are caught up once, each with its own fee, on the day it was paid")
    void backfill() {
        admin = adminToken();
        db.update("update shop_settings set default_delivery_fee_kobo=0");
        variant = post("/admin/products", product("test-wig", "published", variant("tw-18", PAID, 50)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        first = buy(1, null);
        second = buy(2, null);
        var refund = post("/admin/finance/refunds", map("orderId", second[0], "productDeductionPercent", 10, "method", "PAYSTACK"), admin).expect(201).body();
        signedWebhook(map("event", "refund.processed", "data", map("id", Long.parseLong(refund.path("paystackRefundId").asString()),
                "status", "processed", "amount", REFUND, "transaction", map("reference", second[1])))).expect(200);
        db.update("update journal_entries set posted_at=now()-interval '3 days' where reference=?", "order-payment:" + first[0]);
        books(11_000, 0, 0, 2);
        // Paystack cannot be reached for either, so nothing is guessed.
        sync(0, 0, 0);
        books(11_000, 0, 0, 2);
        providers.transactions.put(first[1], new Transaction("success", PAID, 1, FEE));
        sync(1, 0, 0);
        books(10_850, 0, FEE, 1);
        // Paystack changes the status of a refunded payment.
        providers.transactions.put(second[1], new Transaction("reversed", PAID, 2, OTHER_FEE));
        sync(1, 0, 0);
        sync(0, 0, 0);
        books(11_000 - FEES, 0, FEES, 0);
        assertEquals("[1100 0 150, 5100 150 0]", entry("payment-fee:" + first[0]));
        assertEquals("[1100 0 170, 5100 170 0]", entry("payment-fee:" + second[0]));
        assertEquals(2, db.queryForObject("""
                select count(*) from journal_entries f join journal_entries p on p.posted_at=f.posted_at and p.kind='order_payment'
                  and p.metadata->>'orderId'=f.metadata->>'orderId' where f.kind='paystack_fee'
                """, Integer.class));
    }

    @Test @Order(2) @DisplayName("Their payout moves what is left to the bank and does not book the fees again")
    void settlement() {
        payout(100, 2 * PAID, FEES, REFUND);
        sync(0, 1, 0);
        books(0, 11_000 - FEES, FEES, 0);
        assertEquals("[1100 0 10680, 1200 10680 0]", entry("paystack-settlement:100"));
        sync(0, 0, 1);
        books(0, 11_000 - FEES, FEES, 0);
    }

    @Test @Order(3) @DisplayName("A ₦1.50 fee on a ₦100 payment is booked with it, once, even when the webhook is sent again")
    void atPayment() {
        var order = buy(3, FEE);
        pay(order, 3, FEE);
        db.update("delete from payment_webhook_inbox");
        pay(order, 3, FEE);
        assertEquals("[1100 0 150, 5100 150 0]", entry("payment-fee:" + order[0]));
        assertEquals("[1100 10000 0, 4000 0 10000]", entry("order-payment:" + order[0]));
        books(PAID - FEE, 11_000 - FEES, FEES + FEE, 0);
        assertEquals(3, get("/admin/finance/journal?all=true&kind=paystack_fee", admin).expect(200).body().size());
        assertEquals(2, get("/admin/orders/" + order[0], admin).expect(200).body().path("journal").size());
        payout(101, PAID, FEE, 0);
        sync(0, 1, 1);
        books(0, 11_000 - FEES + PAID - FEE, FEES + FEE, 0);
    }

    @Test @Order(4) @DisplayName("When the webhook leaves the fee out, or never comes, Paystack is asked for it")
    void lookedUp() {
        var quiet = place();
        providers.transactions.put(quiet[1], new Transaction("success", PAID, 4, FEE));
        pay(quiet, 4, null);
        assertEquals("[1100 0 150, 5100 150 0]", entry("payment-fee:" + quiet[0]));
        var late = place();
        providers.transactions.put(late[1], new Transaction("success", PAID, 5, OTHER_FEE));
        post("/orders/view", map("reference", late[1], "phone", "08031234567")).expect(200);
        assertEquals("paid", orderStatus(late[0]));
        assertEquals("[1100 0 170, 5100 170 0]", entry("payment-fee:" + late[0]));
        payout(102, 2 * PAID, FEES, 0);
        sync(0, 1, 2);
        books(0, 11_000 - FEES + 3 * PAID - FEE - FEES, 2 * FEES + FEE, 0);
    }

    @Test @Order(5) @DisplayName("An order paid on an earlier link gets the fee of the payment that was made, not of another")
    void earlierLink() {
        var order = buy(6, null);
        db.update("update orders set paystack_reference=paystack_reference||'-2' where id=?", order[0]);
        providers.transactions.put(order[1] + "-2", new Transaction("abandoned", PAID, 7, 999));
        providers.transactions.put(order[1], new Transaction("success", PAID, 6, FEE));
        sync(1, 0, 3);
        assertEquals("[1100 0 150, 5100 150 0]", entry("payment-fee:" + order[0]));
        payout(103, PAID, FEE, 0);
        sync(0, 1, 3);
    }

    @Test @Order(6) @DisplayName("A payout synced by the previous version keeps its fee, and the catch-up does not add it again")
    void alreadySettled() {
        var before = get("/admin/finance/summary?all=true", admin).expect(200).body();
        int bank = before.path("bankAndCashBalanceKobo").asInt(), fees = before.path("paystackFeesKobo").asInt();
        var order = buy(8, null);
        payout(104, PAID, FEE, 0);
        sync(0, 1, 4);
        assertEquals("[1100 0 10000, 1200 9850 0, 5100 150 0]", entry("paystack-settlement:104"));
        db.update("update journal_entries set metadata=metadata-'feesKobo' where reference='paystack-settlement:104'");
        books(0, bank + PAID - FEE, fees + FEE, 1);
        providers.transactions.put(order[1], new Transaction("success", PAID, 8, FEE));
        sync(1, 0, 5);
        books(0, bank + PAID - FEE, fees + FEE, 0);
        // The next payment is not affected.
        buy(9, FEE);
        payout(105, PAID, FEE, 0);
        sync(0, 1, 5);
        books(0, bank + 2 * (PAID - FEE), fees + 2 * FEE, 0);
        assertEquals(0, db.queryForObject("select sum(debit_kobo-credit_kobo) from journal_lines", Integer.class));
    }
}
