package com.geezee.api.e2e.orderprivacy;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Who can see an order", purpose = "The buyer sees everything about their order without typing their phone again. Anyone else needs the phone, and even then sees no personal details.")
class OrderPrivacyE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private static final List<String> PERSONAL = List.of("ada@example.test", "Admiralty", "Ada", "8031234567");
    private String admin, variant, orderId, number, reference, token;

    private Response view(Map<String, Object> body, String session) { return post("/orders/view", body, session); }
    private Response track(Map<String, Object> body, String session) { return post("/orders/track", body, session); }
    private static void assertPrivate(Response response) {
        for (var text : PERSONAL) assertFalse(response.text().contains(text), "shows " + text + ": " + response.text());
    }

    @Test @Order(1) @DisplayName("Checkout settings and shop details give the same delivery times")
    void deliveryTimes() {
        admin = adminToken();
        var times = get("/settings/checkout").expect(200).body().path("deliveryTimes");
        assertEquals("Lagos", times.get(0).path("state").asText());
        assertEquals(2, times.get(0).path("minDays").asInt());
        assertTrue(times.get(1).path("state").isNull());
        assertEquals(7, times.get(1).path("maxDays").asInt());
        assertEquals(times, get("/settings/store").expect(200).body().path("deliveryTimes"));
    }

    @Test @Order(2) @DisplayName("The browser that placed the order sees all of it, with no phone")
    void tokenHolder() {
        variant = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 9)), admin).expect(201)
                .body().path("variants").get(0).path("id").asText();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        orderId = placed.path("orderId").asText();
        number = orderId.substring(0, 8).toUpperCase();
        reference = placed.path("paystackReference").asText();
        token = placed.path("paymentAccessToken").asText();
        var order = view(map("reference", reference, "paymentAccessToken", token), null).expect(200).body();
        assertEquals("ada@example.test", order.path("customerEmail").asText());
        assertEquals("12 Admiralty Way", order.path("delivery").path("address").asText());
        assertEquals(2, order.path("deliveryEstimate").path("minDays").asInt());
        assertTrue(order.path("deliveryEstimate").path("from").isNull(), "no dates before payment");
        assertFalse(order.toString().contains(token));
    }

    @Test @Order(3) @DisplayName("The phone alone shows the order but no name, email, phone or street")
    void phoneHolder() {
        var seen = view(map("reference", reference, "phone", "08031234567"), null).expect(200);
        assertPrivate(seen);
        assertEquals("Lekki, Lagos", seen.body().path("delivery").path("line").asText());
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
        var other = signUp("someone@example.test").path("accessToken").asText();
        view(map("reference", reference), other).expect(404);
        track(map("orderNumber", number), other).expect(404);
    }

    @Test @Order(5) @DisplayName("Tracking opens with the token, and shows when it was paid and when to expect it")
    void tracksWithToken() {
        webhook("charge.success", "success", reference, TOTAL, 1, null).expect(200);
        var tracked = track(map("orderNumber", number, "paymentAccessToken", token), null).expect(200);
        assertPrivate(tracked);
        assertFalse(tracked.body().path("paidAt").asText().isEmpty());
        assertFalse(tracked.body().path("deliveryEstimate").path("to").asText().isEmpty());
        var byPhone = track(map("orderNumber", number, "phone", "08031234567"), null).expect(200);
        assertEquals(tracked.body().path("deliveryEstimate"), byPhone.body().path("deliveryEstimate"));
        assertEquals(orderId, tracked.body().path("actions").path("orderId").asText());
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
        String bola = session.path("accessToken").asText();
        var placed = post("/checkout", with(order(variant, 1), "customerEmail", "bola@example.test"), bola).expect(201).body();
        String id = placed.path("orderId").asText();
        assertEquals("bola@example.test", view(map("reference", id), bola).expect(200).body().path("customerEmail").asText());
        track(map("orderNumber", id.substring(0, 8)), bola).expect(200);
    }

    @Test @Order(8) @DisplayName("There is no estimate once the order has arrived")
    void arrived() {
        put("/admin/orders/" + orderId + "/delivery", map("status", "delivered"), admin).expect(200);
        assertTrue(track(map("orderNumber", number, "paymentAccessToken", token), null).expect(200).body().path("deliveryEstimate").isNull());
    }
}
