package com.geezee.api.e2e.reviews;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Reviews", purpose = "Only people whose order was delivered can review what they bought, and shoppers see a review once the owner publishes it.")
class ReviewsE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000;
    private String admin, ada, bought, other, order, token, photo;

    @BeforeAll
    void seed() {
        admin = adminToken();
        ada = signUp("ada@example.test").path("accessToken").asString();
        var piece = post("/admin/products", product("loved", "published", variant("l-18", PRICE, 9)), admin).expect(201).body();
        bought = piece.path("id").asString();
        other = post("/admin/products", product("other", "published", variant("o-18", PRICE, 9)), admin).expect(201).body().path("id").asString();
        var placed = post("/checkout", order(piece.path("variants").get(0).path("id").asString(), 1), ada).expect(201).body();
        order = placed.path("orderId").asString();
        token = placed.path("paymentAccessToken").asString();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), PRICE + DELIVERY_FEE, 9001, order).expect(200);
    }
    @BeforeEach
    void reset() { clearRateLimits(); }

    private Map<String, Object> review(int rating, String body) { return map("productId", bought, "rating", rating, "body", body); }
    private String path() { return "/orders/" + order + "/reviews"; }
    private JsonNode shown() { return get("/products/loved/reviews").expect(200).body(); }
    private String pendingId() { return get("/admin/reviews", admin).expect(200).body().get(0).path("id").asString(); }
    private void moderate(String status) { patch("/admin/reviews/" + pendingId(), map("status", status), admin).expect(204); }

    @Test @Order(1) @DisplayName("Nothing can be reviewed before the order is delivered")
    void tooEarly() {
        assertEquals(0, post(path() + "/mine", Map.of(), ada).expect(200).body().size());
        post(path(), review(5, "Lovely"), ada).expect(409);
        post(path() + "/photo-url", map("contentType", "image/jpeg", "bytes", 1000), ada).expect(409);
        for (var status : List.of("out_for_delivery", "delivered"))
            put("/admin/orders/" + order + "/delivery", map("status", status, "riderName", "Musa", "riderPhone", "08031234568", "reason", "Seen by the rider"), admin).expect(200);
        var mine = post(path() + "/mine", Map.of(), ada).expect(200).body();
        assertEquals("Wig loved", mine.get(0).path("productName").asString());
        assertTrue(mine.get(0).path("status").isNull());
    }

    @Test @Order(2) @DisplayName("Strangers cannot review it, and the buyer cannot review what was not on the order")
    void onlyBuyers() {
        post(path(), review(1, "Bad")).expect(404);
        post(path(), with(review(1, "Bad"), "paymentAccessToken", "0".repeat(64))).expect(404);
        post(path(), review(1, "Bad"), signUp("ben@example.test").path("accessToken").asString()).expect(404);
        post(path(), with(review(1, "Bad"), "productId", other), ada).expect(404);
    }

    @Test @Order(3) @DisplayName("Photos are images of a sensible size, kept with the order")
    void photos() {
        post(path() + "/photo-url", map("contentType", "image/svg+xml", "bytes", 1000), ada).expect(400);
        post(path() + "/photo-url", map("contentType", "video/mp4", "bytes", 1000), ada).expect(400);
        post(path() + "/photo-url", map("contentType", "image/jpeg", "bytes", 9_000_000), ada).expect(400);
        var upload = post(path() + "/photo-url", map("contentType", "image/jpeg", "bytes", 1000), ada).expect(201).body();
        assertTrue(upload.path("uploadUrl").asString().contains("content-length"), "size is signed: " + upload);
        photo = upload.path("publicUrl").asString();
        assertTrue(photo.startsWith("https://media.test/reviews/e2e/" + order + "/"), photo);
    }

    @Test @Order(4) @DisplayName("Odd ratings, empty words and photos from elsewhere are refused")
    void validates() {
        post(path(), review(0, "Hm"), ada).expect(400);
        post(path(), review(6, "Hm"), ada).expect(400);
        post(path(), review(4, "   "), ada).expect(400);
        for (var bad : List.of("https://evil.test/a.jpg", "https://media.test/products/e2e/a.jpg", photo + "/../../x.jpg"))
            post(path(), with(review(4, "Nice"), "photos", List.of(bad)), ada).expect(400);
    }

    @Test @Order(5) @DisplayName("A review waits for the owner before shoppers see it")
    void waits() {
        var mine = post(path(), with(review(5, " Lovely <b>hair</b> "), "photos", List.of(photo), "paymentAccessToken", token)).expect(200).body();
        assertEquals("pending", mine.get(0).path("status").asString());
        assertEquals(0, shown().path("count").asInt());
        get("/admin/reviews", ada).expect(403);
        patch("/admin/reviews/" + pendingId(), map("status", "published"), ada).expect(403);
        patch("/admin/reviews/" + pendingId(), map("status", "great"), admin).expect(400);
        patch("/admin/reviews/none", map("status", "published"), admin).expect(404);
    }

    @Test @Order(6) @DisplayName("Once published, shoppers see it with a short name and no contact details")
    void published() {
        moderate("published");
        var reviews = shown();
        assertEquals(1, reviews.path("count").asInt());
        assertEquals(5.0, reviews.path("average").asDouble());
        var first = reviews.path("items").get(0);
        assertEquals("Ada O.", first.path("authorName").asString());
        assertEquals("Lovely <b>hair</b>", first.path("body").asString());
        assertEquals(photo, first.path("photos").get(0).asString());
        assertFalse(reviews.toString().contains("example.test") || reviews.toString().contains(order.substring(0, 8) + "\""), reviews.toString());
    }

    @Test @Order(7) @DisplayName("Changing a review replaces it and has it checked again")
    void changes() {
        post(path(), review(3, "Shed a little after a month"), ada).expect(200);
        assertEquals(0, shown().path("count").asInt());
        assertEquals(1, get("/admin/reviews", admin).expect(200).body().size());
        moderate("rejected");
        assertEquals(0, shown().path("count").asInt());
        assertEquals("rejected", post(path() + "/mine", Map.of(), ada).expect(200).body().get(0).path("status").asString());
        assertEquals(1, get("/admin/reviews?status=rejected", admin).expect(200).body().size());
        get("/admin/reviews?status=odd", admin).expect(400);
    }

    @Test @Order(8) @DisplayName("Someone who collected their order can review it too")
    void pickedUp() {
        patch("/admin/settings", map("pickupAddress", "5 Allen Avenue, Ikeja"), admin).expect(200);
        var variant = db.queryForObject("select id from product_variants where sku='o-18'", String.class);
        var body = with(order(variant, 1), "pickup", true);
        body.remove("delivery");
        var placed = post("/checkout", body, ada).expect(201).body();
        var id = placed.path("orderId").asString();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), PRICE, 9002, id).expect(200);
        for (var status : List.of("ready_for_pickup", "picked_up")) put("/admin/orders/" + id + "/delivery", map("status", status), admin).expect(200);
        assertEquals("pending", post("/orders/" + id + "/reviews", map("productId", other, "rating", 4, "body", "Good"), ada).expect(200).body().get(0).path("status").asString());
    }
}
