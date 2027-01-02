package com.geezee.api.e2e.checkoutpayment;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Checkout and payment", purpose = "A guest reserves stock, pays through Paystack and gets a confirmation. Money received is always recorded, whatever order events arrive in.")
class CheckoutPaymentE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private String admin, plenty, scarce, orderId, reference, token;
    private Map<String, Object> request;

    @BeforeAll
    void seed() {
        admin = adminToken();
        plenty = variantOf(post("/admin/products", product("plenty", "published", variant("plenty-18", PRICE, 50)), admin).expect(201));
        scarce = variantOf(post("/admin/products", product("scarce", "published", variant("scarce-18", PRICE, 1)), admin).expect(201));
        providers.mails.clear();
    }
    private static String variantOf(Response product) { return product.body().path("variants").get(0).path("id").asString(); }

    private tools.jackson.databind.JsonNode place(Map<String, Object> body) { return post("/checkout", body).expect(201).body(); }
    private long payments(String order) {
        return db.queryForObject("select count(*) from journal_entries where reference=?", Long.class, "order-payment:" + order);
    }

    @Test @Order(1) @DisplayName("Checkout totals the bag with delivery and reserves stock")
    void checksOut() {
        request = order(plenty, 1);
        var placed = place(request);
        orderId = placed.path("orderId").asString();
        reference = placed.path("paystackReference").asString();
        token = placed.path("paymentAccessToken").asString();
        assertEquals(TOTAL, placed.path("totalKobo").asInt());
        assertEquals(49, stock(plenty));
    }

    @Test @Order(2) @DisplayName("Submitting twice returns the same order and reserves once")
    void isIdempotent() {
        assertEquals(orderId, place(request).path("orderId").asString());
        assertEquals(49, stock(plenty));
    }

    @Test @Order(3) @DisplayName("Going back and correcting details updates the unpaid order")
    void correctsDetails() {
        var corrected = with(request, "customerPhone", "08099999999", "customerEmail", "ada.new@example.test",
                "delivery", map("country", "Nigeria", "state", "Oyo", "city", "Ibadan", "address", "1 Ring Road"));
        assertEquals(orderId, place(corrected).path("orderId").asString());
        var order = post("/orders/view", map("reference", reference, "paymentAccessToken", token)).expect(200).body();
        assertEquals("Ibadan", order.path("delivery").path("city").asString());
        assertEquals("ada.new@example.test", order.path("customerEmail").asString());
        assertEquals(49, stock(plenty));
    }

    @Test @Order(4) @DisplayName("Payment link needs the order's own token")
    void startsPayment() {
        post("/orders/" + orderId + "/payment", Map.of("paymentAccessToken", "guess")).expect(404);
        var url = post("/orders/" + orderId + "/payment", Map.of("paymentAccessToken", token)).expect(201).body().path("checkoutUrl").asString();
        assertTrue(url.contains(reference), url);
        assertEquals(TOTAL, providers.initialized.get(reference).path("amount").asInt());
        assertEquals("http://shop.test/checkout/complete", providers.initialized.get(reference).path("callback_url").asString());
    }

    @Test @Order(5) @DisplayName("Leaving Paystack and paying again gives a working link")
    void retriesPayment() {
        var url = post("/orders/" + orderId + "/payment", Map.of("paymentAccessToken", token)).expect(201).body().path("checkoutUrl").asString();
        var next = url.substring(url.lastIndexOf('/') + 1);
        assertNotEquals(reference, next, "Paystack refuses a used reference");
        get("/orders/by-reference/" + next + "?phone=08099999999").expect(200);
    }

    @Test @Order(6) @DisplayName("Webhooks with a bad signature are refused")
    void checksSignature() {
        send("POST", "/webhooks/paystack", Map.of("event", "charge.success"), null,
                Map.of("Paystack-Signature", "t=0,v1=whk_bad:" + "0".repeat(128))).expect(401);
        assertEquals("placed", orderStatus(orderId));
    }

    @Test @Order(7) @DisplayName("Paying the first link after a retry still marks the order paid")
    void paysOldReference() {
        webhook("charge.success", "success", reference, TOTAL, 9001, orderId).expect(200);
        assertEquals("paid", orderStatus(orderId));
    }

    @Test @Order(8) @DisplayName("A repeated webhook posts the payment once")
    void repeatedWebhook() {
        webhook("charge.success", "success", reference, TOTAL, 9001, orderId).expect(200);
        assertEquals(1, payments(orderId));
        assertEquals(0, db.queryForObject("select sum(debit_kobo-credit_kobo) from journal_lines", Integer.class));
    }

    @Test @Order(9) @DisplayName("Confirmation email lists the items, total and address")
    void confirms() {
        var mail = providers.mails.stream().filter(m -> m.to().equals("ada.new@example.test")).findFirst().orElseThrow();
        assertEquals(2, providers.mails.size(), "one to the customer, one to the owner");
        for (var text : List.of("Wig plenty", "PLENTY-18", "103,500", "1 Ring Road")) assertTrue(mail.html().contains(text), "email mentions " + text);
    }

    @Test @Order(10) @DisplayName("A paid order cannot be paid again")
    void refusesSecondPayment() {
        assertEquals("Order is paid", post("/orders/" + orderId + "/payment", Map.of("paymentAccessToken", token)).expect(409).message());
    }

    @Test @Order(11) @DisplayName("Order lookup needs the matching phone, in any format")
    void looksUpOrder() {
        get("/orders/by-reference/" + orderId).expect(404);
        get("/orders/by-reference/" + orderId + "?phone=08030000000").expect(404);
        get("/orders/by-reference/" + orderId + "?phone=%2B234%20809%20999%209999").expect(200);
    }

    @Test @Order(12) @DisplayName("Order page confirms with Paystack when the webhook is late")
    void verifiesWithoutWebhook() {
        var placed = place(order(plenty, 1));
        var ref = placed.path("paystackReference").asString();
        providers.transactions.put(ref, new com.geezee.api.e2e.support.FakeProviders.Transaction("success", TOTAL, 9002));
        assertEquals("paid", get("/orders/by-reference/" + ref + "?phone=08031234567").expect(200).body().path("status").asString());
    }

    @Test @Order(13) @DisplayName("A failed charge cancels the order and returns the stock")
    void failedCharge() {
        var placed = place(order(scarce, 1));
        assertEquals(0, stock(scarce));
        post("/checkout", order(scarce, 1)).expect(409);
        webhook("charge.failed", "failed", placed.path("paystackReference").asString(), TOTAL, 9003, null).expect(200);
        assertEquals("cancelled", orderStatus(placed.path("orderId").asString()));
        assertEquals(1, stock(scarce));
        orderId = placed.path("orderId").asString();
        reference = placed.path("paystackReference").asString();
    }

    @Test @Order(14) @DisplayName("Card declined, then accepted: the payment is recorded and stock taken again")
    void successAfterFailure() {
        webhook("charge.success", "success", reference, TOTAL, 9004, orderId).expect(200);
        assertEquals("paid", orderStatus(orderId));
        assertEquals(1, payments(orderId));
        assertEquals(0, stock(scarce));
    }

    @Test @Order(15) @DisplayName("A payment for the wrong amount does not mark the order paid")
    void wrongAmount() {
        var placed = place(order(plenty, 1));
        webhook("charge.success", "success", placed.path("paystackReference").asString(), 100, 9005, null).expect(200);
        assertEquals("placed", orderStatus(placed.path("orderId").asString()));
    }

    @Test @Order(16) @DisplayName("Bad bags are refused: too many, unknown, empty, repeated, unpublished")
    void validatesBag() {
        post("/checkout", order(plenty, 999)).expect(409);
        post("/checkout", order("missing", 1)).expect(400);
        post("/checkout", with(order(plenty, 1), "lines", List.of())).expect(400);
        post("/checkout", order(plenty, 0)).expect(400);
        post("/checkout", with(order(plenty, 1), "lines", List.of(map("variantId", plenty, "quantity", 1), map("variantId", plenty, "quantity", 1)))).expect(400);
        var hidden = variantOf(post("/admin/products", product("hidden", "draft", variant("hidden-18", PRICE, 5)), admin).expect(201));
        post("/checkout", order(hidden, 1)).expect(400);
        post("/checkout", with(order(plenty, 1), "delivery", map("country", "Nigeria", "state", "Atlantis", "city", "Lekki", "address", "1 Road"))).expect(400);
    }

    @Test @Order(17) @DisplayName("Signed-in shoppers see only their own orders")
    void ownOrders() {
        var ada = signUp("ada@example.test").path("accessToken").asString();
        var ben = signUp("ben@example.test").path("accessToken").asString();
        clearRateLimits();
        var placed = post("/checkout", order(plenty, 2), ada).expect(201).body();
        assertEquals(placed.path("orderId").asString(), get("/orders/mine", ada).expect(200).body().get(0).path("id").asString());
        assertEquals(0, get("/orders/mine", ben).expect(200).body().size());
        get("/orders/mine").expect(401);
    }

    @Test @Order(18) @DisplayName("Card declined, then accepted: the order page confirms when the webhook is late")
    void verifiesAfterDecline() {
        clearRateLimits();
        var placed = place(order(plenty, 1));
        var ref = placed.path("paystackReference").asString();
        int reserved = stock(plenty);
        webhook("charge.failed", "failed", ref, TOTAL, 9006, null).expect(200);
        providers.transactions.put(ref, new com.geezee.api.e2e.support.FakeProviders.Transaction("failed", TOTAL, 9006));
        assertEquals("cancelled", get("/orders/by-reference/" + ref + "?phone=08031234567").expect(200).body().path("status").asString());
        providers.transactions.put(ref, new com.geezee.api.e2e.support.FakeProviders.Transaction("success", TOTAL, 9007));
        assertEquals("paid", get("/orders/by-reference/" + ref + "?phone=08031234567").expect(200).body().path("status").asString());
        webhook("charge.success", "success", ref, TOTAL, 9007, null).expect(200);
        assertEquals(1, payments(placed.path("orderId").asString()));
        assertEquals(reserved, stock(plenty));
    }

    @Test @Order(19) @DisplayName("Card declined, then accepted: a new payment is refused when the webhook is late")
    void refusesPaymentAfterLateSuccess() {
        var placed = place(order(plenty, 1));
        var id = placed.path("orderId").asString();
        var ref = placed.path("paystackReference").asString();
        var pay = Map.of("paymentAccessToken", placed.path("paymentAccessToken").asString());
        webhook("charge.failed", "failed", ref, TOTAL, 9008, null).expect(200);
        assertEquals("Order is cancelled", post("/orders/" + id + "/payment", pay).expect(409).message());
        providers.transactions.put(ref, new com.geezee.api.e2e.support.FakeProviders.Transaction("success", TOTAL, 9009));
        assertEquals("Order is paid", post("/orders/" + id + "/payment", pay).expect(409).message());
        assertEquals("paid", orderStatus(id));
    }

    @Test @Order(20) @DisplayName("Order lookup needs the whole reference, even with the right phone")
    void needsWholeReference() {
        var ref = place(order(plenty, 1)).path("paystackReference").asString();
        for (var phone : db.queryForList("select distinct customer_phone from orders", String.class))
            for (var part : List.of("GZ", "GZ-", "G", ref.substring(0, ref.length() - 1)))
                get("/orders/by-reference/" + part + "?phone=" + phone.replace("+", "%2B")).expect(404);
        get("/orders/by-reference/" + ref + "?phone=08031234567").expect(200);
    }

    @Test @Order(21) @DisplayName("The owner is emailed each paid order, with everything needed to send it")
    void tellsOwner() {
        clearRateLimits();
        providers.mails.clear();
        var placed = place(order(plenty, 2));
        assertTrue(providers.mails.isEmpty(), "nothing until it is paid");
        webhook("charge.success", "success", placed.path("paystackReference").asString(), 2L * PRICE + DELIVERY_FEE, 9101, null).expect(200);
        var mail = providers.mails.stream().filter(m -> m.to().equals(ADMIN)).findFirst().orElseThrow();
        assertTrue(mail.subject().contains("203,500"), mail.subject());
        for (var text : List.of("Ada Obi", "+2348031234567", "ada@example.test", "12 Admiralty Way", "PLENTY-18", "http://shop.test/admin/orders/" + placed.path("orderId").asString()))
            assertTrue(mail.html().contains(text) && mail.text().contains(text), "email mentions " + text);
        patch("/admin/settings", Map.of("contactEmail", "hello@geezee.test"), admin).expect(200);
        var next = place(order(plenty, 1));
        webhook("charge.success", "success", next.path("paystackReference").asString(), TOTAL, 9102, null).expect(200);
        assertTrue(providers.mails.stream().anyMatch(m -> m.to().equals("hello@geezee.test")), "contact email, once there is one");
        assertTrue(providers.mails.get(providers.mails.size() - 1).html().contains("hello@geezee.test"), "footer shows the shop's own email");
    }

    @Test @Order(22) @DisplayName("Stock held by an abandoned checkout goes back on sale after two hours")
    void releasesAbandoned() {
        clearRateLimits();
        var last = variantOf(post("/admin/products", product("last-one", "published", variant("last-18", PRICE, 1)), admin).expect(201));
        var abandoned = place(order(last, 1));
        String id = abandoned.path("orderId").asString();
        db.update("update orders set updated_at=now()-interval '119 minutes' where id=?", id);
        post("/checkout", order(last, 1)).expect(409);
        db.update("update orders set updated_at=now()-interval '121 minutes' where id=?", id);
        post("/checkout", order(last, 1)).expect(201);
        assertEquals("cancelled", orderStatus(id));
        assertEquals(0, stock(last));
    }
}
