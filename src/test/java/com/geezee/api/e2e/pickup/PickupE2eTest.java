package com.geezee.api.e2e.pickup;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Pickup", purpose = "A customer can collect an order instead of having it delivered, and pays no delivery fee.")
class PickupE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000;
    private static final String SHOP = "5 Allen Avenue, Ikeja";
    private String admin, variant, orderId;

    private Map<String, Object> pickup() {
        var body = order(variant, 1);
        body.remove("delivery");
        body.put("pickup", true);
        return body;
    }
    private Response update(String id, Object... fields) { return put("/admin/orders/" + id + "/delivery", map(fields), admin); }
    private JsonNode track(String id) {
        return post("/orders/track", Map.of("orderNumber", id.substring(0, 8), "phone", "08031234567")).expect(200).body();
    }
    private String pay(JsonNode placed, long transaction) {
        webhook("charge.success", "success", placed.path("paystackReference").asString(), placed.path("totalKobo").asLong(), transaction, null).expect(200);
        return placed.path("orderId").asString();
    }

    @Test @Order(1) @DisplayName("Pickup is off until the shop gives an address")
    void off() {
        admin = adminToken();
        variant = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 1)), admin).expect(201)
                .body().path("variants").get(0).path("id").asString();
        assertTrue(get("/settings/checkout").expect(200).body().path("pickupAddress").isNull());
        assertEquals("Pickup is not available right now", post("/checkout", pickup()).expect(400).message());
        assertEquals(SHOP, patch("/admin/settings", map("pickupAddress", SHOP), admin).expect(200).body().path("pickupAddress").asString());
        assertEquals(SHOP, get("/settings/checkout").expect(200).body().path("pickupAddress").asString());
    }

    @Test @Order(2) @DisplayName("Delivery still needs an address")
    void deliveryNeedsAddress() {
        var body = pickup();
        body.put("pickup", false);
        post("/checkout", body).expect(400);
        body.remove("pickup");
        post("/checkout", body).expect(400);
        body.put("pickup", "yes");
        post("/checkout", body).expect(400);
    }

    @Test @Order(3) @DisplayName("Switching to pickup drops the fee and works for the last one in stock")
    void switching() {
        var delivery = order(variant, 1);
        var first = post("/checkout", delivery).expect(201).body();
        assertEquals(PRICE + DELIVERY_FEE, first.path("totalKobo").asInt());
        var body = pickup();
        body.put("idempotencyKey", delivery.get("idempotencyKey"));
        var second = post("/checkout", body).expect(201).body();
        orderId = second.path("orderId").asString();
        assertNotEquals(first.path("orderId").asString(), orderId);
        assertEquals(PRICE, second.path("totalKobo").asInt());
        assertEquals("cancelled", orderStatus(first.path("orderId").asString()));
        assertEquals(0, stock(variant));
        assertEquals(orderId, post("/checkout", body).expect(201).body().path("orderId").asString(), "a double click keeps the order");
        providers.mails.clear();
        pay(second, 1);
        assertEquals("paid", orderStatus(orderId));
        assertTrue(providers.mails.get(0).html().contains("Pickup from " + SHOP), providers.mails.get(0).html());
    }

    @Test @Order(4) @DisplayName("Paid order cannot be swapped by sending the same checkout again")
    void paidIsKept() {
        db.update("update orders set checkout_idempotency_key='paid-order-key' where id=?", orderId);
        var body = order(variant, 1);
        body.put("idempotencyKey", "paid-order-key");
        assertEquals(orderId, post("/checkout", body).expect(201).body().path("orderId").asString());
        assertEquals("paid", orderStatus(orderId));
    }

    @Test @Order(5) @DisplayName("The shop sees it is a pickup, and cannot send it out")
    void shopView() {
        var listed = get("/admin/deliveries", admin).expect(200).body();
        assertEquals(1, listed.size());
        assertTrue(listed.get(0).path("pickup").asBoolean());
        var d = get("/admin/dashboard", admin).expect(200).body();
        assertEquals(1, d.path("toFulfil").asInt());
        assertEquals("Pickup", d.path("recentOrders").get(0).path("locationLine").asString());
        assertTrue(get("/admin/orders/" + orderId, admin).expect(200).body().path("pickup").asBoolean());
        update(orderId, "status", "out_for_delivery", "riderName", "Musa", "riderPhone", "08029998888").expect(400);
        update(orderId, "status", "delivered").expect(400);
    }

    @Test @Order(6) @DisplayName("The customer is told where to collect it, and it is closed once picked up")
    void collected() {
        assertEquals(SHOP, track(orderId).path("pickupAddress").asString());
        providers.mails.clear();
        update(orderId, "status", "picked_up").expect(409);
        update(orderId, "status", "ready_for_pickup").expect(200);
        var mail = providers.mails.get(0);
        assertTrue(mail.subject().contains("ready for pickup") && mail.html().contains("Pick up from: " + SHOP), mail.html());
        update(orderId, "status", "picked_up").expect(200);
        assertEquals("picked_up", track(orderId).path("tracking").path("status").asString());
        assertEquals(0, get("/admin/deliveries", admin).expect(200).body().size());
        assertEquals(1, get("/admin/deliveries?done=true", admin).expect(200).body().size());
    }

    @Test @Order(7) @DisplayName("Someone who paid for delivery can still collect it")
    void changedMind() {
        db.update("update product_variants set stock=1 where id=?", variant);
        var id = pay(post("/checkout", order(variant, 1)).expect(201).body(), 2);
        assertFalse(track(id).path("pickup").asBoolean());
        assertTrue(update(id, "status", "ready_for_pickup").expect(409).message().contains("This order is for delivery"));
        var collect = map("status", "ready_for_pickup", "reason", "Asked to collect", "emailCustomer", true);
        var saved = post("/admin/orders/" + id + "/delivery/correction", collect, admin).expect(200).body();
        assertTrue(saved.path("emailed").asBoolean());
        assertEquals(0, saved.path("choices").path("next").size());
        assertTrue(saved.path("choices").path("corrections").toString().contains("picked_up"));
        assertTrue(track(id).path("pickup").asBoolean());
        assertEquals(SHOP, track(id).path("pickupAddress").asString());
    }
}
