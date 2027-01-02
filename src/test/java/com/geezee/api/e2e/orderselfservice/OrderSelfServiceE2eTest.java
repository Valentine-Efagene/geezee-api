package com.geezee.api.e2e.orderselfservice;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.e2e.support.FakeProviders.RefundMode;
import com.geezee.api.e2e.support.FakeProviders.Transaction;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Resuming, cancelling and receipts", purpose = "A customer can finish paying for the same order, cancel it before it is sent out, and keep a receipt. Money only goes back once the shop approves.")
class OrderSelfServiceE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private String admin, ada, last, other;
    private Placed order;
    private long transaction = 7000;

    private record Placed(String id, String reference, String token) {
        static Placed of(JsonNode b) { return new Placed(b.path("orderId").asString(), b.path("paystackReference").asString(), b.path("paymentAccessToken").asString()); }
        String number() { return id.substring(0, 8).toUpperCase(); }
    }

    @BeforeAll
    void seed() {
        admin = adminToken();
        ada = signUp("ada@example.test").path("accessToken").asString();
        last = variantOf("last-one", 1);
        other = variantOf("plenty", 50);
        providers.mails.clear();
    }
    @BeforeEach
    void reset() { clearRateLimits(); providers.refundMode = RefundMode.OK; }

    private String variantOf(String slug, int stock) {
        return post("/admin/products", product(slug, "published", variant(slug + "-18", PRICE, stock)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
    }
    private Placed place(Map<String, Object> body, String session) { return Placed.of(post("/checkout", body, session).expect(201).body()); }
    private void pay(Placed o) { webhook("charge.success", "success", o.reference(), TOTAL, ++transaction, o.id()).expect(200); }
    private Placed paidGuest() { var o = place(order(other, 1), null); pay(o); return o; }
    private Response cancel(Placed o, String reason) { return post("/orders/" + o.id() + "/cancel", map("paymentAccessToken", o.token(), "reason", reason)); }
    private Response decide(Placed o, boolean approve, String note) {
        return post("/admin/orders/" + o.id() + "/cancellation", map("approve", approve, "note", note), admin);
    }
    private Response shopCancels(Placed o, String reason, String note, String session) {
        return post("/admin/orders/" + o.id() + "/cancel", map("reason", reason, "note", note), session);
    }
    private JsonNode adminOrder(Placed o) { return get("/admin/orders/" + o.id(), admin).expect(200).body(); }
    private JsonNode seen(Placed o) { return post("/orders/view", map("reference", o.id(), "paymentAccessToken", o.token())).expect(200).body(); }
    private List<String> mailsTo(String to) { return providers.mails.stream().filter(m -> m.to().equals(to)).map(m -> m.subject()).toList(); }

    @Test @Order(1) @DisplayName("The account shows when an unpaid order will be let go, and pays for that same order with no token")
    void resumes() {
        order = place(order(last, 1), ada);
        assertEquals(0, stock(last));
        var mine = get("/orders/mine", ada).expect(200).body().get(0);
        assertEquals("now", mine.path("actions").path("cancel").asString());
        var due = java.time.Instant.parse(mine.path("actions").path("payBefore").asString());
        assertTrue(due.isAfter(java.time.Instant.now().plusSeconds(118 * 60)), "about two hours: " + due);
        assertTrue(post("/orders/" + order.id() + "/payment", Map.of(), ada).expect(201).body().path("checkoutUrl").asString().contains(order.reference()));
        post("/orders/" + order.id() + "/payment", Map.of()).expect(404);
        post("/orders/" + order.id() + "/payment", Map.of(), signUp("ben@example.test").path("accessToken").asString()).expect(404);
    }

    @Test @Order(2) @DisplayName("Going back to pay keeps the pieces held for longer")
    void holdsLonger() {
        db.update("update orders set updated_at=now()-interval '119 minutes' where id=?", order.id());
        post("/orders/" + order.id() + "/payment", Map.of(), ada).expect(201);
        assertTrue(db.queryForObject("select updated_at>now()-interval '1 minute' from orders where id=?", Boolean.class, order.id()));
    }

    @Test @Order(3) @DisplayName("The same bag from another device continues the order instead of finding it out of stock")
    void sameBagElsewhere() {
        assertEquals(order.id(), place(order(last, 1), ada).id());
        assertEquals(1, get("/orders/mine", ada).expect(200).body().size());
        post("/checkout", order(last, 1)).expect(409);
    }

    @Test @Order(4) @DisplayName("Changing the bag replaces the unpaid order, but only for whoever placed it")
    void changedBag() {
        var guest = place(order(other, 2), null);
        assertEquals(48, stock(other));
        var three = with(order(other, 3), "previousOrderId", guest.id());
        var kept = place(with(three, "previousPaymentAccessToken", "0".repeat(64)), null);
        assertEquals("placed", orderStatus(guest.id()), "a stranger's token changes nothing");
        assertEquals(45, stock(other));
        var next = place(with(order(other, 4), "previousOrderId", guest.id(), "previousPaymentAccessToken", guest.token()), null);
        assertEquals("cancelled", orderStatus(guest.id()));
        assertEquals(43, stock(other));
        cancel(next, null).expect(200);
        cancel(kept, null).expect(200);
        assertEquals(50, stock(other));
    }

    @Test @Order(5) @DisplayName("A bag with nothing in common leaves the unpaid order alone")
    void unrelatedBag() {
        var next = place(with(order(other, 1), "previousOrderId", order.id()), ada);
        assertEquals("placed", orderStatus(order.id()));
        cancel(next, null).expect(200);
    }

    @Test @Order(6) @DisplayName("Changing the bag just after paying is stopped, so nothing is bought twice")
    void paidMeanwhile() {
        var guest = place(order(other, 1), null);
        providers.transactions.put(guest.reference(), new Transaction("success", TOTAL, ++transaction));
        var refused = post("/checkout", with(order(other, 2), "previousOrderId", guest.id(), "previousPaymentAccessToken", guest.token())).expect(409);
        assertEquals("PREVIOUS_ORDER_PAID", refused.body().path("code").asString());
        assertEquals("paid", orderStatus(guest.id()));
        db.update("update product_variants set stock=50 where id=?", other);
    }

    @Test @Order(7) @DisplayName("Cancelling an unpaid order frees its stock at once, and it can no longer be paid for or cancelled")
    void cancelsUnpaid() {
        post("/orders/" + order.id() + "/cancel", Map.of()).expect(404);
        var cancelled = post("/orders/" + order.id() + "/cancel", Map.of(), ada).expect(200).body();
        assertEquals("cancelled", cancelled.path("status").asString());
        assertTrue(cancelled.path("actions").path("cancel").isNull() && cancelled.path("actions").path("payBefore").isNull());
        assertEquals(1, stock(last));
        post("/orders/" + order.id() + "/payment", Map.of(), ada).expect(409);
        post("/orders/" + order.id() + "/cancel", Map.of(), ada).expect(409);
        assertEquals(1, stock(last));
    }

    @Test @Order(8) @DisplayName("Cancelling as the payment arrives does not cancel the paid order")
    void cancelRacesPayment() {
        var guest = place(order(other, 1), null);
        providers.transactions.put(guest.reference(), new Transaction("success", TOTAL, ++transaction));
        assertTrue(cancel(guest, null).expect(409).message().contains("has just arrived"));
        assertEquals("paid", orderStatus(guest.id()));
        assertTrue(seen(guest).path("cancellation").isNull());
    }

    @Test @Order(9) @DisplayName("Cancelling a paid order asks the shop, tells both sides, and moves no money or stock")
    void asks() {
        order = paidGuest();
        providers.mails.clear();
        int before = stock(other);
        assertEquals("request", seen(order).path("actions").path("cancel").asString());
        var asked = cancel(order, "  Wrong length  ").expect(200).body();
        assertEquals("requested", asked.path("cancellation").path("status").asString());
        assertEquals("Wrong length", asked.path("cancellation").path("reason").asString());
        assertEquals("paid", asked.path("status").asString());
        assertEquals(before, stock(other));
        assertEquals(0, providers.refundsIssued.size());
        cancel(order, null).expect(409);
        assertEquals(1, mailsTo("ada@example.test").size());
        assertEquals(List.of("Cancel order " + order.number() + "? ₦103,500"), mailsTo(ADMIN));
    }

    @Test @Order(10) @DisplayName("Someone with only the phone sees that a request exists, but not why, and cannot act on the order")
    void phoneOnly() {
        for (var response : List.of(post("/orders/view", map("reference", order.id(), "phone", "08031234567")).expect(200),
                post("/orders/track", map("orderNumber", order.number(), "phone", "08031234567")).expect(200))) {
            assertEquals("requested", response.body().path("cancellation").path("status").asString());
            assertTrue(response.body().path("actions").isNull());
            assertFalse(response.text().contains("Wrong length"));
        }
        post("/orders/" + order.id() + "/receipt", Map.of()).expect(404);
    }

    @Test @Order(11) @DisplayName("The shop sees the request, and cannot send the order out before answering it")
    void blocksDispatch() {
        var listed = get("/admin/dashboard", admin).expect(200).body().path("cancellationRequests");
        assertEquals(1, listed.size());
        assertEquals("Wrong length", listed.get(0).path("reason").asString());
        var row = get("/admin/deliveries", admin).expect(200).body();
        assertTrue(java.util.stream.StreamSupport.stream(row.spliterator(), false)
                .anyMatch(d -> d.path("orderId").asString().equals(order.id()) && d.path("cancellationRequested").asBoolean()));
        put("/admin/orders/" + order.id() + "/delivery", map("status", "preparing"), admin).expect(409);
        post("/admin/orders/" + order.id() + "/cancellation", map("approve", true), ada).expect(403);
    }

    @Test @Order(12) @DisplayName("When Paystack refuses the refund, the request stays open and nothing changes")
    void refundRefused() {
        providers.refundMode = RefundMode.REJECT;
        int before = stock(other);
        decide(order, true, null).expect(400);
        assertEquals("requested", seen(order).path("cancellation").path("status").asString());
        assertEquals(before, stock(other));
    }

    @Test @Order(13) @DisplayName("Approving refunds the full amount once, returns the stock and takes it off the delivery list")
    void approves() {
        providers.mails.clear();
        int before = stock(other);
        assertEquals("approved", decide(order, true, "Sorry to see it go").expect(200).body().path("cancellation").path("status").asString());
        assertEquals(1, providers.refundsIssued.size());
        assertEquals((long) TOTAL, providers.refundsIssued.get(0).get("amount"));
        assertEquals(before + 1, stock(other));
        decide(order, true, null).expect(409);
        assertEquals(before + 1, stock(other));
        assertEquals(1, providers.refundsIssued.size());
        assertFalse(get("/admin/deliveries", admin).expect(200).text().contains(order.id()));
        put("/admin/orders/" + order.id() + "/delivery", map("status", "preparing"), admin).expect(409);
        var mail = providers.mails.get(0);
        assertTrue(mail.subject().startsWith("Your order has been cancelled") && mail.text().contains("Sorry to see it go"), mail.text());
        assertEquals(0, seen(order).path("refundedKobo").asInt(), "Paystack has not finished yet");
    }

    @Test @Order(14) @DisplayName("The customer sees the amount once Paystack has processed it")
    void refundLands() {
        providers.refundsIssued.get(0).put("status", "processed");
        signedWebhook(map("event", "refund.processed", "data", map("status", "processed", "transaction_reference", order.reference(),
                "refund_reference", null, "amount", Long.toString(TOTAL), "currency", "NGN"))).expect(200);
        assertEquals(TOTAL, seen(order).path("refundedKobo").asInt());
        assertEquals(0, db.queryForObject("select sum(debit_kobo-credit_kobo) from journal_lines", Integer.class));
    }

    @Test @Order(15) @DisplayName("A refund the shop already sent is not sent again on approval")
    void alreadyRefunded() {
        var o = paidGuest();
        cancel(o, null).expect(200);
        post("/admin/finance/refunds", map("orderId", o.id(), "method", "PAYSTACK", "productRefundKobo", PRICE, "shippingRefundKobo", DELIVERY_FEE), admin).expect(201);
        int sent = providers.refundsIssued.size();
        decide(o, true, null).expect(200);
        assertEquals(sent, providers.refundsIssued.size());
    }

    @Test @Order(16) @DisplayName("Declining explains why, and the order goes ahead")
    void declines() {
        order = paidGuest();
        cancel(order, null).expect(200);
        providers.mails.clear();
        decide(order, false, "It is already packed").expect(200);
        assertTrue(providers.mails.get(0).text().contains("It is already packed"));
        assertEquals("It is already packed", seen(order).path("cancellation").path("note").asString());
        assertTrue(seen(order).path("actions").path("cancel").isNull());
        put("/admin/orders/" + order.id() + "/delivery", map("status", "preparing"), admin).expect(200);
    }

    @Test @Order(17) @DisplayName("The delivery email carries the code once a rider has the parcel, and it can no longer be cancelled")
    void sentOut() {
        order = paidGuest();
        put("/admin/orders/" + order.id() + "/delivery", map("status", "preparing"), admin).expect(200);
        assertEquals("request", seen(order).path("actions").path("cancel").asString());
        providers.mails.clear();
        put("/admin/orders/" + order.id() + "/delivery", map("status", "out_for_delivery", "riderName", "Musa", "riderPhone", "08029998888"), admin).expect(200);
        var mail = providers.mails.get(0);
        String key = emailedKey("ada@example.test");
        String code = post("/orders/view", map("reference", order.id(), "paymentAccessToken", key)).expect(200).body().path("tracking").path("deliveryCode").asString();
        assertTrue(code.matches("\\d{4}"), code);
        assertTrue(mail.html().contains("Delivery code: " + code) && mail.text().contains("Delivery code: " + code), mail.text());
        assertTrue(mail.html().contains("/track?order=" + order.number() + "#key=" + key), "the link opens the order");
        assertFalse(mail.html().contains(order.token()), "the token that never expires stays out of emails");

        assertTrue(seen(order).path("actions").path("cancel").isNull());
        assertTrue(cancel(order, null).expect(409).message().contains("already been sent out"));
        providers.mails.clear();
        put("/admin/orders/" + order.id() + "/delivery", map("status", "delivered", "reason", "Seen by the rider"), admin).expect(200);
        assertFalse(providers.mails.get(0).text().contains("Delivery code"));
    }

    @Test @Order(18) @DisplayName("The shop cancels an unpaid order with a reason, which frees its stock, and only an admin can")
    void shopCancelsUnpaid() {
        assertTrue(shopCancels(order, "Too late", null, admin).expect(409).message().contains("already been sent out"));
        assertFalse(adminOrder(order).path("canCancel").asBoolean());
        int before = stock(other);
        order = place(order(other, 1), ada);
        assertTrue(adminOrder(order).path("canCancel").asBoolean());
        shopCancels(order, "Fake order", null, null).expect(401);
        shopCancels(order, "Fake order", null, ada).expect(403);
        shopCancels(order, null, null, admin).expect(400);
        shopCancels(order, "  ", null, admin).expect(400);
        assertEquals("placed", orderStatus(order.id()));
        providers.mails.clear();
        var cancelled = shopCancels(order, "Fake order", "Please order again", admin).expect(200).body();
        assertEquals("cancelled", cancelled.path("status").asString());
        assertEquals("Fake order", cancelled.path("cancellation").path("shopReason").asString());
        assertEquals(ADMIN, cancelled.path("cancellation").path("decidedBy").asString());
        assertEquals(before, stock(other));
        assertTrue(providers.mails.get(0).text().contains("Please order again"));
        assertFalse(providers.mails.get(0).text().contains("Fake order"), "the reason is for the shop");
        assertFalse(seen(order).toString().contains("Fake order") || seen(order).toString().contains(ADMIN));
        shopCancels(order, "Again", null, admin).expect(409);
        assertEquals(before, stock(other));
    }

    @Test @Order(19) @DisplayName("A payment that arrives after the shop cancelled waits for the shop to send it back")
    void paidAfterShopCancelled() {
        pay(order);
        assertEquals("requested", adminOrder(order).path("cancellation").path("status").asString());
        assertTrue(seen(order).path("cancellation").isNull());
        assertTrue(put("/admin/orders/" + order.id() + "/delivery", map("status", "preparing"), admin).expect(409).message().contains("being cancelled"));
        int before = stock(other);
        decide(order, true, null).expect(200);
        assertEquals(before + 1, stock(other));
        assertEquals("approved", seen(order).path("cancellation").path("status").asString());
    }

    @Test @Order(20) @DisplayName("An order just paid is not cancelled as unpaid. Cancelled again, it is refunded, its stock returns, and who and why are kept")
    void shopCancelsPaid() {
        order = place(order(other, 1), null);
        providers.transactions.put(order.reference(), new Transaction("success", TOTAL, ++transaction));
        assertTrue(shopCancels(order, "Damaged", null, admin).expect(409).message().contains("has just arrived"));
        assertEquals("paid", orderStatus(order.id()));
        int before = stock(other), refunded = providers.refundsIssued.size();

        providers.refundMode = RefundMode.REJECT;
        shopCancels(order, "Damaged", null, admin).expect(400);
        assertTrue(adminOrder(order).path("cancellation").isNull(), "a failed refund changes nothing");
        assertEquals("request", seen(order).path("actions").path("cancel").asString());
        assertEquals(before, stock(other));

        providers.refundMode = RefundMode.OK;
        providers.mails.clear();
        var cancelled = shopCancels(order, "Damaged", "Sorry, it was damaged", admin).expect(200).body();
        assertEquals("approved", cancelled.path("cancellation").path("status").asString());
        assertEquals("Damaged", cancelled.path("cancellation").path("shopReason").asString());
        assertEquals(ADMIN, cancelled.path("cancellation").path("decidedBy").asString());
        assertEquals(refunded + 1, providers.refundsIssued.size());
        assertEquals(before + 1, stock(other));
        assertTrue(mailsTo("ada@example.test").get(0).contains("cancelled"));
        shopCancels(order, "Again", null, admin).expect(409);
        assertEquals(before + 1, stock(other));
        assertEquals(refunded + 1, providers.refundsIssued.size());
        var view = seen(order);
        assertTrue(view.path("cancellation").path("byShop").asBoolean());
        assertFalse(view.toString().contains("\"Damaged\""));
    }

    @Test @Order(21) @DisplayName("The customer's own request is answered, not overruled, but one that was declined can be cancelled later")
    void shopAfterRequest() {
        order = paidGuest();
        cancel(order, "Wrong length").expect(200);
        assertTrue(shopCancels(order, "Sold out", null, admin).expect(409).message().contains("already waiting"));
        decide(order, false, null).expect(200);
        var cancelled = shopCancels(order, "Sold out", null, admin).expect(200).body().path("cancellation");
        assertEquals("Wrong length", cancelled.path("reason").asString());
        assertEquals("Sold out", cancelled.path("shopReason").asString());
        order = paidGuest();
        put("/admin/orders/" + order.id() + "/delivery", map("status", "out_for_delivery", "riderName", "Musa", "riderPhone", "08029998888"), admin).expect(200);
        shopCancels(order, "Sold out", null, admin).expect(409);
        assertEquals("paid", orderStatus(order.id()));
    }

    @Test @Order(22) @DisplayName("The receipt shows what was paid, escapes names, and is only for the buyer of a paid order")
    void receipt() {
        var body = with(order(other, 1), "customerName", "Ada <b>Obi</b>");
        var o = place(body, null);
        var access = map("paymentAccessToken", o.token());
        post("/orders/" + o.id() + "/receipt", access).expect(409);
        pay(o);
        var receipt = post("/orders/" + o.id() + "/receipt", access).expect(200).body();
        assertEquals("geezee-receipt-" + o.number() + ".html", receipt.path("fileName").asString());
        var html = receipt.path("html").asString();
        for (var text : List.of(o.number(), "Wig plenty", "₦100,000", "₦3,500", "₦103,500", "12 Admiralty Way", "Ada &lt;b&gt;Obi"))
            assertTrue(html.contains(text), "receipt has " + text + ": " + html);
        assertFalse(html.contains("Jane") || html.contains("{{"), "no sample values");
        post("/orders/" + o.id() + "/receipt", map("paymentAccessToken", "0".repeat(64))).expect(404);
    }
}
