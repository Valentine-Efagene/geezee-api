package com.geezee.api.e2e.orderprivacy;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.orders.service.OrderLinks;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;


@ApiJourney(title = "Who can see an order", purpose = "The buyer sees everything about their order without typing their phone again. Anyone else needs the phone, and even then sees no personal details.")
class OrderPrivacyE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private static final List<String> PERSONAL = List.of("ada@example.test", "Admiralty", "Ada", "8031234567");
    private static final Map<String, Object> OUT = map("status", "out_for_delivery", "riderName", "Musa", "riderPhone", "08029998888");
    @Autowired OrderLinks links;
    private String admin, variant, orderId, number, reference, token;

    @BeforeEach void freshLimits() { clearRateLimits(); }

    private Response view(Map<String, Object> body, String session) {
 return post("/orders/view", body, session); }
    private Response track(Map<String, Object> body, String session) { return post("/orders/track", body, session); }
    private static void assertPrivate(Response response) {
        for (var text : PERSONAL) assertFalse(response.text().contains(text), "shows " + text + ": " + response.text());
    }

    @Test @Order(1) @DisplayName("Checkout settings and shop details give the same delivery times")
    void deliveryTimes() {
        admin = adminToken();
        var times = get("/settings/checkout").expect(200).body().path("deliveryTimes");
        assertEquals("Lagos", times.get(0).path("state").asString());
        assertEquals(2, times.get(0).path("minDays").asInt());
        assertTrue(times.get(1).path("state").isNull());
        assertEquals(7, times.get(1).path("maxDays").asInt());
        assertEquals(times, get("/settings/store").expect(200).body().path("deliveryTimes"));
    }

    @Test @Order(2) @DisplayName("The browser that placed the order sees all of it, with no phone")
    void tokenHolder() {
        variant = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 9)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        orderId = placed.path("orderId").asString();
        number = orderId.substring(0, 8).toUpperCase();
        reference = placed.path("paystackReference").asString();
        token = placed.path("paymentAccessToken").asString();
        var order = view(map("reference", reference, "paymentAccessToken", token), null).expect(200).body();
        assertEquals("ada@example.test", order.path("customerEmail").asString());
        assertEquals("12 Admiralty Way", order.path("delivery").path("address").asString());
        assertEquals(2, order.path("deliveryEstimate").path("minDays").asInt());
        assertTrue(order.path("deliveryEstimate").path("from").isNull(), "no dates before payment");
        assertFalse(order.toString().contains(token));
    }

    @Test @Order(3) @DisplayName("The phone alone shows the order but no name, email, phone or street")
    void phoneHolder() {
        var seen = view(map("reference", reference, "phone", "08031234567"), null).expect(200);
        assertPrivate(seen);
        assertEquals("Lekki, Lagos", seen.body().path("delivery").path("line").asString());
        assertEquals(TOTAL, seen.body().path("totalKobo").asInt());
        assertPrivate(get("/orders/by-reference/" + reference + "?phone=08031234567").expect(200));
    }

    @Test @Order(4) @DisplayName("A wrong token, a wrong phone or nothing at all finds no order")
    void strangers() {
        view(map("reference", reference, "paymentAccessToken", "0".repeat(64)), null).expect(404);
        view(map("reference", reference, "phone", "08039999999"), null).expect(404);
        view(map("reference", reference), null).expect(404);
        track(map("orderNumber", number, "paymentAccessToken", "0".repeat(64)), null).expect(404);
        track(map("orderNumber", number), null).expect(400);
        var other = signUp("someone@example.test").path("accessToken").asString();
        view(map("reference", reference), other).expect(404);
        track(map("orderNumber", number), other).expect(404);
    }

    @Test @Order(5) @DisplayName("Tracking opens with the token, and shows when it was paid and when to expect it")
    void tracksWithToken() {
        webhook("charge.success", "success", reference, TOTAL, 1, null).expect(200);
        var tracked = track(map("orderNumber", number, "paymentAccessToken", token), null).expect(200);
        assertPrivate(tracked);
        assertFalse(tracked.body().path("paidAt").asString().isEmpty());
        assertFalse(tracked.body().path("deliveryEstimate").path("to").asString().isEmpty());
        var byPhone = track(map("orderNumber", number, "phone", "08031234567"), null).expect(200);
        assertEquals(tracked.body().path("deliveryEstimate"), byPhone.body().path("deliveryEstimate"));
        assertEquals(orderId, tracked.body().path("actions").path("orderId").asString());
        assertTrue(byPhone.body().path("actions").isNull(), "a phone alone cannot act on the order");
        assertFalse(byPhone.text().contains(orderId));
    }

    @Test @Order(6) @DisplayName("The confirmation email has the items, amounts, dates and a tracking link, in both versions")
    void confirmationEmail() {
        var mail = providers.mails.stream().filter(m -> m.to().equals("ada@example.test")).findFirst().orElseThrow();
        String today = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.UK)
                .format(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lagos")));
        for (var text : List.of("Wig wig", "× 1", "₦100,000", "₦3,500", "₦103,500", "business days", today,
                "http://shop.test/track?order=" + number)) {
            assertTrue(mail.html().contains(text), "html has " + text + ": " + mail.html());
            assertTrue(mail.text().contains(text), "text has " + text + ": " + mail.text());
        }
        assertFalse(mail.html().contains("{{") || mail.text().contains("{{"));
    }

    @Test @Order(7) @DisplayName("A signed-in customer opens their own order with neither phone nor token")
    void owner() {
        JsonNode session = signUp("bola@example.test");
        String bola = session.path("accessToken").asString();
        var placed = post("/checkout", with(order(variant, 1), "customerEmail", "bola@example.test"), bola).expect(201).body();
        String id = placed.path("orderId").asString();
        assertEquals("bola@example.test", view(map("reference", id), bola).expect(200).body().path("customerEmail").asString());
        track(map("orderNumber", id.substring(0, 8)), bola).expect(200);
    }

    @Test @Order(8) @DisplayName("Out for delivery, the phone or the checkout token shows the status but never the delivery code")
    void codeHidden() {
        providers.mails.clear();
        put("/admin/orders/" + orderId + "/delivery", OUT, admin).expect(200);
        String code = db.queryForObject("select delivery_code from order_deliveries where order_id=?", String.class, orderId);
        for (var response : List.of(track(map("orderNumber", number, "phone", "08031234567"), null),
                view(map("reference", reference, "phone", "08031234567"), null),
                get("/orders/by-reference/" + reference + "?phone=08031234567"),
                track(map("orderNumber", number, "paymentAccessToken", token), null),
                view(map("reference", reference, "paymentAccessToken", token), null))) {
            assertEquals("out_for_delivery", response.expect(200).body().path("tracking").path("status").asString());
            assertTrue(response.body().path("tracking").path("deliveryCode").isNull(), response.text());
        }
        assertEquals(code, codeFor(emailedKey("ada@example.test")));
    }

    @Test @Order(9) @DisplayName("The confirmation page gets a key that opens tracking, and someone with only the phone does not")
    void pageKey() {
        String key = view(map("reference", reference, "paymentAccessToken", token), null).expect(200).body().path("trackingKey").asString();
        assertTrue(codeFor(key).matches("\\d{4}"));
        assertTrue(view(map("reference", reference, "phone", "08031234567"), null).expect(200).body().path("trackingKey").isNull());
        assertEquals(key, view(map("reference", reference, "paymentAccessToken", key), null).expect(200).body().path("trackingKey").asString(),
                "asking again does not make it last longer");
    }

    @Test @Order(10) @DisplayName("An expired or altered link, or one for another order, does not open the order")
    void badLinks() {
        String good = links.key(orderId, Instant.now().plusSeconds(60)), expired = links.key(orderId, Instant.now().minusSeconds(1));
        var parts = good.split("\\.");
        track(map("orderNumber", number, "paymentAccessToken", good), null).expect(200);
        for (var bad : List.of(expired, links.key("another-order", Instant.now().plusSeconds(60)), parts[0] + "." + (Long.parseLong(parts[1]) + 9999) + "." + parts[2],
                good.substring(0, good.length() - 2) + "xx", "v1..", "v2." + parts[1] + "." + parts[2])) {
            track(map("orderNumber", number, "paymentAccessToken", bad), null).expect(404);
            view(map("reference", reference, "paymentAccessToken", bad), null).expect(404);
            var withPhone = track(map("orderNumber", number, "phone", "08031234567", "paymentAccessToken", bad), null).expect(200);
            assertTrue(withPhone.body().path("tracking").path("deliveryCode").isNull());
        }
        post("/orders/" + orderId + "/receipt", map("paymentAccessToken", expired)).expect(404);
    }

    @Test @Order(11) @DisplayName("The signed-in owner sees the code, even from an expired link")
    void ownerSeesCode() {
        String bola = post("/auth/token", Map.of("email", "bola@example.test", "password", PASSWORD)).expect(200).body().path("accessToken").asString();
        var placed = post("/checkout", with(order(variant, 1), "customerEmail", "bola@example.test"), bola).expect(201).body();
        String id = placed.path("orderId").asString();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), TOTAL, 2, null).expect(200);
        put("/admin/orders/" + id + "/delivery", OUT, admin).expect(200);
        String expired = links.key(id, Instant.now().minusSeconds(1));
        assertTrue(view(map("reference", id), bola).expect(200).body().path("tracking").path("deliveryCode").asString().matches("\\d{4}"));
        assertTrue(track(map("orderNumber", id.substring(0, 8), "paymentAccessToken", expired), bola).expect(200).body()
                .path("tracking").path("deliveryCode").asString().matches("\\d{4}"));
        assertTrue(get("/orders/mine", bola).expect(200).text().contains("\"deliveryCode\":\""));
    }

    @Test @Order(12) @DisplayName("An owner's own wording that leaves out the code and link still reaches the customer with both")
    void customWording() {
        var original = get("/admin/email-templates/delivery_update", admin).expect(200).body();
        patch("/admin/email-templates/delivery_update", map("textBody", "Dear {{greeting}} it is coming!", "htmlBody", "<p>It is coming!</p>"), admin).expect(200);
        put("/admin/orders/" + orderId + "/delivery", map("status", "failed", "riderName", "Musa", "riderPhone", "08029998888", "reason", "Gate was locked"), admin).expect(200);
        assertFalse(providers.mails.get(providers.mails.size() - 1).text().contains("#key="), "nothing is added when there is no code");
        put("/admin/orders/" + orderId + "/delivery", OUT, admin).expect(200);
        String code = db.queryForObject("select delivery_code from order_deliveries where order_id=?", String.class, orderId);
        var mail = providers.mails.get(providers.mails.size() - 1);
        for (var body : List.of(mail.text(), mail.html())) assertTrue(body.contains("It is coming!".substring(3)) && body.contains("Delivery code: " + code)
                && body.contains("/track?order=" + number + "#key=v1."), body);
        assertEquals(code, codeFor(emailedKey("ada@example.test")));
        // Templates outlive a journey.
        patch("/admin/email-templates/delivery_update", map("textBody", original.path("textBody").asString(), "htmlBody", original.path("htmlBody").asString()), admin).expect(200);
    }

    private String codeFor(String key) {
        return track(map("orderNumber", number, "paymentAccessToken", key), null).expect(200).body().path("tracking").path("deliveryCode").asString();
    }

    @Test @Order(13) @DisplayName("There is no estimate once the order has arrived")
    void arrived() {
        put("/admin/orders/" + orderId + "/delivery", map("status", "delivered", "reason", "Seen by the rider"), admin).expect(200);
        assertTrue(track(map("orderNumber", number, "paymentAccessToken", token), null).expect(200).body().path("deliveryEstimate").isNull());
    }
}
