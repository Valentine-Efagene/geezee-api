package com.geezee.api.e2e.delivery;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Delivery and tracking", purpose = "The shop records who is delivering a paid order and how far it has got, and only its customer can follow it.")
class DeliveryE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    private String admin, orderId, unpaid, number;

    private Response update(Object... fields) { return put("/admin/orders/" + orderId + "/delivery", map(fields), admin); }
    private Response correct(Object... fields) { return post("/admin/orders/" + orderId + "/delivery/correction", map(fields), admin); }
    private JsonNode adminOrder() { return get("/admin/orders/" + orderId, admin).expect(200).body(); }
    private List<String> next() { return strings(adminOrder().path("deliveryChoices").path("next")); }
    private static List<String> strings(JsonNode list) { return StreamSupport.stream(list.spliterator(), false).map(JsonNode::asString).toList(); }
    private Response track(String order, String phone) { return post("/orders/track", Map.of("orderNumber", order, "phone", phone)); }
    private JsonNode tracking() { return track(number, "08031234567").expect(200).body().path("tracking"); }
    /** As the customer reads it, from the link in their email. */
    private String code() {
        return post("/orders/track", Map.of("orderNumber", number, "paymentAccessToken", emailedKey("ada@example.test"))).expect(200)
                .body().path("tracking").path("deliveryCode").asString();
    }
    private Response confirm(String token, String code) { return post("/rider/handoff/" + token + "/confirm", Map.of("code", code)); }
    /** Sends the order out and returns the key in the rider's link. */
    private String sendOut() {
        return tokenOf(update("status", "out_for_delivery", "riderName", "Tunde Ade", "riderPhone", "08020000000").expect(200).body());
    }
    private static String tokenOf(JsonNode saved) {
        String link = saved.path("riderHandoffUrl").asString();
        return link.substring(link.lastIndexOf('/') + 1);
    }
    private long toDeliver() { return get("/admin/dashboard", admin).expect(200).body().path("toFulfil").asLong(); }

    @Test @Order(1) @DisplayName("A paid order waits to be delivered, an unpaid one does not")
    void waiting() {
        admin = adminToken();
        var variant = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 9)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        unpaid = post("/checkout", order(variant, 1)).expect(201).body().path("orderId").asString();
        var placed = post("/checkout", order(variant, 1)).expect(201).body();
        orderId = placed.path("orderId").asString();
        number = orderId.substring(0, 8).toUpperCase();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), TOTAL, 1, null).expect(200);
        var list = get("/admin/deliveries", admin).expect(200).body();
        assertEquals(1, list.size());
        assertEquals(orderId, list.get(0).path("orderId").asString());
        assertTrue(list.get(0).path("status").isNull());
        assertEquals("12 Admiralty Way, Lekki, Lagos", list.get(0).path("addressLine").asString());
        assertEquals(1, toDeliver());
        assertTrue(tracking().isNull());
    }

    @Test @Order(2) @DisplayName("Only the owner can update a delivery, and only for a paid order")
    void access() {
        var body = Map.of("status", "preparing");
        var customer = signUp("ada@example.test").path("accessToken").asString();
        put("/admin/orders/" + orderId + "/delivery", body, null).expect(401);
        put("/admin/orders/" + orderId + "/delivery", body, customer).expect(403);
        get("/admin/deliveries", customer).expect(403);
        put("/admin/orders/" + unpaid + "/delivery", body, admin).expect(409);
        put("/admin/orders/nope/delivery", body, admin).expect(404);
        update("status", "teleported").expect(400);
        update().expect(400);
        var correction = map("status", "preparing", "reason", "Mistake", "emailCustomer", false);
        post("/admin/orders/" + orderId + "/delivery/correction", correction, null).expect(401);
        post("/admin/orders/" + orderId + "/delivery/correction", correction, customer).expect(403);
    }

    @Test @Order(3) @DisplayName("An order cannot go out without someone to deliver it")
    void needsRider() {
        assertEquals(List.of("preparing", "shipped", "out_for_delivery"), next());
        update("status", "shipped").expect(400);
        update("status", "out_for_delivery", "company", "GIG Logistics").expect(400);
        update("status", "out_for_delivery", "riderName", "Musa Bello").expect(400);
        assertEquals("Enter a valid rider phone number",
                update("status", "out_for_delivery", "riderName", "Musa Bello", "riderPhone", "call me").expect(400).message());
        assertTrue(tracking().isNull());
    }

    @Test @Order(4) @DisplayName("Each new status is emailed to the customer, with the rider once it is on its way")
    void emails() {
        providers.mails.clear();
        assertTrue(update("status", "preparing", "riderName", "Musa Bello", "riderPhone", "08029998888").expect(200)
                .body().path("emailed").asBoolean());
        assertFalse(providers.mails.get(0).html().contains("Musa"));
        assertTrue(tracking().path("courier").isNull(), "the rider is not the customer's business yet");

        update("status", "out_for_delivery", "riderName", "Musa <b>Bello</b>", "riderPhone", "0802 999 8888",
                "company", "GIG Logistics", "trackingNumber", "GL-22", "note", "Arriving by 4pm").expect(200);
        assertEquals(2, providers.mails.size());
        var mail = providers.mails.get(1);
        assertEquals("ada@example.test", mail.to());
        assertTrue(mail.subject().contains("out for delivery") && mail.subject().contains(number), mail.subject());
        assertTrue(mail.html().contains("Musa &lt;b&gt;Bello") && mail.html().contains("+2348029998888"), mail.html());
        assertTrue(mail.html().contains("Arriving by 4pm") && mail.html().contains("GL-22"), mail.html());
        assertTrue(mail.html().contains("http://shop.test/track?order=" + number), mail.html());
        assertEquals("+2348029998888", tracking().path("courier").path("riderPhone").asString());
    }

    @Test @Order(5) @DisplayName("Changing only the rider's details does not email or add to the history")
    void riderOnly() {
        assertTrue(update("status", "out_for_delivery", "riderName", "Tunde Ade", "riderPhone", "08020000000").expect(200)
                .body().path("emailed").isNull());
        assertEquals(2, providers.mails.size());
        assertEquals("Tunde Ade", tracking().path("courier").path("riderName").asString());
        assertEquals(2, tracking().path("events").size());
    }

    @Test @Order(6) @DisplayName("Tracking needs the order number and the phone used at checkout")
    void trackingAccess() {
        track("#" + number.toLowerCase(), "+234 803 123 4567").expect(200);
        track(number, "08039999999").expect(404);
        track(number.substring(0, 7), "08031234567").expect(404);
        track("%", "08031234567").expect(404);
        var found = track(number, "08031234567").expect(200);
        assertFalse(found.text().contains("ada@example.test") || found.text().contains("Admiralty"), found.text());
    }

    @Test @Order(7) @DisplayName("The update is kept when the email cannot be sent")
    void mailDown() {
        var gone = update("status", "failed", "riderName", "Tunde Ade", "riderPhone", "08020000000").expect(400);
        assertEquals("Add the reason the delivery failed", gone.message());
        update("status", "failed", "riderName", "Tunde Ade", "riderPhone", "08020000000", "reason", "x", "retryOn", "2020-01-01").expect(400);
        update("status", "failed", "riderName", "Tunde Ade", "riderPhone", "08020000000", "reason", "x", "retryOn", "soon").expect(400);
        assertEquals("out_for_delivery", tracking().path("status").asString());
        String tomorrow = LocalDate.now(ZoneId.of("Africa/Lagos")).plusDays(1).toString();
        providers.mailDown = true;
        var saved = update("status", "failed", "riderName", "Tunde Ade", "riderPhone", "08020000000", "reason", "Gate was locked", "note", "Nobody home",
                "retryOn", tomorrow).expect(200).body();
        providers.mailDown = false;
        assertFalse(saved.path("emailed").asBoolean(true));
        assertEquals("failed", tracking().path("status").asString());
        assertEquals("Nobody home", tracking().path("events").get(0).path("note").asString());
        assertEquals(tomorrow, tracking().path("events").get(0).path("retryOn").asString());
        assertTrue(tracking().path("events").get(0).path("reason").isNull(), "the reason is for the shop");
        assertEquals("Gate was locked", adminOrder().path("tracking").path("events").get(0).path("reason").asString());
        assertEquals(1, toDeliver());
    }

    @Test @Order(8) @DisplayName("Delivered without the customer's code needs a reason. The order then leaves the waiting list and the rider's phone is hidden")
    void delivered() {
        assertEquals("Add a reason for marking this delivered without the customer's code",
                update("status", "delivered", "riderName", "Tunde Ade", "riderPhone", "08020000000").expect(400).message());
        update("status", "delivered", "riderName", "Tunde Ade", "riderPhone", "08020000000", "reason", "Customer called to say it came").expect(200);
        assertEquals("Customer called to say it came", adminOrder().path("tracking").path("events").get(0).path("reason").asString());
        assertEquals(0, toDeliver());
        assertEquals(0, get("/admin/deliveries", admin).expect(200).body().size());
        assertEquals(1, get("/admin/deliveries?done=true", admin).expect(200).body().size());
        assertTrue(tracking().path("courier").isNull());
        assertEquals("Tunde Ade", get("/admin/orders/" + orderId, admin).expect(200).body()
                .path("tracking").path("courier").path("riderName").asString());
    }

    @Test @Order(9) @DisplayName("A rider link locks after the wrong codes the shop allows, even sent at once, until it sends a new one")
    void riderCodeLimit() {
        assertEquals(List.of(), next());
        for (var status : List.of("preparing", "shipped", "out_for_delivery", "failed", "returned_to_store", "ready_for_pickup", "picked_up"))
            update("status", status, "riderName", "Tunde Ade", "riderPhone", "08020000000", "reason", "x").expect(409);
        assertEquals("delivered", tracking().path("status").asString());
        correct("status", "failed", "reason", "It came back", "emailCustomer", false).expect(200);
        clearRateLimits();
        String locked = sendOut();
        String code = code(), wrong = code.equals("1000") ? "2000" : "1000", guess = wrong;
        var answers = IntStream.range(0, 15).parallel().mapToObj(i -> confirm(locked, guess).status()).toList();
        assertEquals(5, Collections.frequency(answers, 401), answers.toString());
        assertEquals(10, Collections.frequency(answers, 429), answers.toString());
        assertTrue(confirm(locked, code).expect(429).message().contains("Too many wrong codes"));
        assertEquals("out_for_delivery", tracking().path("status").asString());

        update("status", "failed", "riderName", "Tunde Ade", "riderPhone", "08020000000", "reason", "Wrong codes").expect(200);
        String fresh = sendOut();
        patch("/admin/settings", map("deliveryCodeMaxAttempts", 3), admin).expect(200);
        clearRateLimits();
        code = code();

        confirm(locked, code).expect(404);
        wrong = code.equals("1000") ? "2000" : "1000";
        for (int i = 0; i < 3; i++) confirm(fresh, wrong).expect(401);
        confirm(fresh, code).expect(429);
        // Allowing more tries opens the same link again.
        patch("/admin/settings", map("deliveryCodeMaxAttempts", 4), admin).expect(200);
        assertTrue(adminOrder().path("tracking").path("riderLink").path("openedAt").isNull());
        assertTrue(get("/rider/handoff/" + fresh, null).expect(200).body().path("confirmedAt").isNull());
        String opened = adminOrder().path("tracking").path("riderLink").path("openedAt").asString();
        assertTrue(opened.startsWith("20"), opened);
        var done = confirm(fresh, code).expect(200).body();
        assertEquals("delivered", tracking().path("status").asString());
        assertEquals(number, done.path("orderNumber").asString());
        var again = get("/rider/handoff/" + fresh, null).expect(200).body();
        assertEquals(done.path("confirmedAt").asString(), again.path("confirmedAt").asString());
        assertEquals(number, again.path("orderNumber").asString());
        confirm(fresh, code).expect(410);
        var link = adminOrder().path("tracking").path("riderLink");
        assertEquals(done.path("confirmedAt").asString(), link.path("confirmedAt").asString());
        assertEquals(opened, link.path("openedAt").asString(), "only the first time counts");
        post("/admin/orders/" + orderId + "/delivery/rider-link", null, admin).expect(409);
        assertTrue(adminOrder().path("tracking").path("events").get(0).path("reason").isNull(), "the code is enough");
    }

    @Test @Order(10) @DisplayName("A mistake is put right with a reason, emailing the customer only if asked, and a full refund stops the delivery")
    void corrected() {
        providers.mails.clear();
        assertEquals("Add a reason for the correction", correct("status", "preparing", "emailCustomer", false).expect(400).message());
        correct("status", "preparing", "reason", "x").expect(400);
        correct("status", "delivered", "reason", "x", "emailCustomer", false).expect(409);
        assertEquals("delivered", tracking().path("status").asString());
        assertTrue(correct("status", "preparing", "reason", "Wrong order", "emailCustomer", false).expect(200).body().path("emailed").isNull());
        assertEquals(0, providers.mails.size());
        var event = adminOrder().path("tracking").path("events").get(0);
        assertEquals("preparing", event.path("status").asString());
        assertEquals("Wrong order", event.path("reason").asString());
        assertTrue(event.path("correction").asBoolean());
        assertFalse(tracking().path("events").get(0).path("correction").asBoolean(true), "nor is the customer told it was a mistake");
        assertEquals("Tunde Ade", adminOrder().path("tracking").path("courier").path("riderName").asString(), "the rider stays");
        assertEquals(1, toDeliver());

        // The shop ends a link, then makes new ones. The code in the customer's email keeps working.
        String path = "/admin/orders/" + orderId + "/delivery/rider-link";
        delete(path, admin).expect(409);
        clearRateLimits();
        String first = sendOut(), known = code();
        get("/rider/handoff/" + first, null).expect(200);
        delete(path, null).expect(401);
        var revoked = delete(path, admin).expect(200).body();
        assertTrue(revoked.path("riderHandoffUrl").isNull() && revoked.path("delivery").path("riderLink").isNull(), revoked.toString());
        get("/rider/handoff/" + first, null).expect(404);
        confirm(first, known).expect(404);
        String second = tokenOf(post(path, null, admin).expect(200).body());
        get("/rider/handoff/" + second, null).expect(200);
        var renewed = post(path, null, admin).expect(200).body();
        assertTrue(renewed.path("delivery").path("riderLink").path("openedAt").isNull(), "the new link was not opened yet");
        confirm(second, known).expect(404);
        assertEquals(known, code());
        confirm(tokenOf(renewed), known).expect(200);
        correct("status", "preparing", "reason", "Wrong order", "emailCustomer", false).expect(200);
        get("/rider/handoff/" + tokenOf(renewed), null).expect(404);

        // Entered by the shop instead of the rider, the customer's code is reason enough.
        sendOut();
        String code = code();
        var rider = new Object[] {"status", "delivered", "riderName", "Tunde Ade", "riderPhone", "08020000000", "deliveryCode", null};
        rider[7] = code.equals("1000") ? "2000" : "1000";
        update(rider).expect(400);
        rider[7] = code;
        update(rider).expect(200);
        assertTrue(correct("status", "out_for_delivery", "reason", "Wrong order again", "emailCustomer", true).expect(200).body().path("emailed").asBoolean());

        update("status", "returned_to_store").expect(400);
        update("status", "returned_to_store", "reason", "Customer travelled").expect(200);
        assertEquals(List.of("preparing", "shipped", "out_for_delivery"), next());
        assertEquals(1, toDeliver());
        post("/admin/finance/refunds", map("orderId", orderId, "productRefundKobo", PRICE, "shippingRefundKobo", DELIVERY_FEE,
                "method", "MANUAL_TRANSFER"), admin)
                .expect(201);
        assertEquals(0, toDeliver());
    }

    @Test @Order(11) @DisplayName("Guessing order numbers is cut off, while a tracking page can keep asking for news")
    void rateLimit() {
        clearRateLimits();
        for (int i = 0; i < 40; i++) track(number, "08031234567").expect(200);
        for (int i = 0; i < 20; i++) track("0000000" + (i % 10), "08031234567").expect(404);
        track(number, "08031234567").expect(429);
    }
}
