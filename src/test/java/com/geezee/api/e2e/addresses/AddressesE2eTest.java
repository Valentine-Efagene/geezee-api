package com.geezee.api.e2e.addresses;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Saved delivery addresses", purpose = "A signed-in customer keeps an address book, picks a default, and checks out with a saved or new address.")
class AddressesE2eTest extends ApiE2eTest {
    private static final int PRICE = 1_000_000;
    private String token, other, variant, firstId, secondId;

    @Test @Order(1) @DisplayName("The address book starts empty and guests cannot open it")
    void empty() {
        get("/addresses").expect(401);
        token = signUp("ada@example.test").path("accessToken").asString();
        other = signUp("ben@example.test").path("accessToken").asString();
        assertEquals(0, get("/addresses", token).expect(200).body().path("items").size());
        var admin = adminToken();
        variant = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 20)), admin)
                .expect(201).body().path("variants").get(0).path("id").asString();
    }

    @Test @Order(2) @DisplayName("The first address becomes the default and phones are stored as +234")
    void createsDefault() {
        var created = post("/addresses", address("Ada", "Obi", "08031234567", "Lekki", true), token).expect(201).body();
        firstId = created.path("id").asString();
        assertTrue(created.path("isDefault").asBoolean());
        assertEquals("+2348031234567", created.path("phone").asString());
        assertEquals("Lagos", created.path("state").asString());
        assertEquals("Lekki", created.path("city").asString());
    }

    @Test @Order(3) @DisplayName("A second address can take over as default")
    void secondDefault() {
        var created = post("/addresses", address("Ada", "Obi", "+2348099999999", "Ikeja", false), token).expect(201).body();
        secondId = created.path("id").asString();
        assertFalse(created.path("isDefault").asBoolean());
        post("/addresses/" + secondId + "/default", Map.of(), token).expect(200);
        var items = get("/addresses", token).expect(200).body().path("items");
        assertEquals(secondId, items.get(0).path("id").asString());
        assertTrue(items.get(0).path("isDefault").asBoolean());
        assertFalse(items.get(1).path("isDefault").asBoolean());
    }

    @Test @Order(4) @DisplayName("Unknown areas and another customer's address are refused")
    void validates() {
        post("/addresses", address("Ada", "Obi", "08031234567", "Nowhere", false), token).expect(400);
        post("/addresses", with(address("Ada", "Obi", "12345", "Lekki", false)), token).expect(400);
        patch("/addresses/" + firstId, Map.of("landmark", "Near the mall"), other).expect(404);
        get("/addresses", other).expect(200);
        assertEquals(0, get("/addresses", other).expect(200).body().path("items").size());
    }

    @Test @Order(5) @DisplayName("Checkout can use a saved address and later edits do not change the order")
    void checkoutSaved() {
        var body = order(variant, 1);
        body.remove("delivery");
        body.put("addressId", firstId);
        body.remove("customerPhone");
        var placed = post("/checkout", body, token).expect(201).body();
        String orderId = placed.path("orderId").asString();
        patch("/addresses/" + firstId, Map.of("address", "99 New Street"), token).expect(200);
        var mine = get("/orders/mine", token).expect(200).body().get(0);
        assertEquals(orderId, mine.path("id").asString());
        assertEquals("12 Admiralty Way", mine.path("delivery").path("address").asString());
        assertEquals("+2348031234567", mine.path("customerPhone").asString());
        assertEquals("Ada", mine.path("delivery").path("recipientFirstName").asString());
    }

    @Test @Order(6) @DisplayName("A signed-in shopper with no phone is asked for one")
    void needsPhone() {
        db.update("update users set phone=null where email=?", "ada@example.test");
        db.update("update customer_addresses set phone='' where id=?", firstId);
        var body = order(variant, 1);
        body.remove("delivery");
        body.remove("customerPhone");
        body.put("addressId", firstId);
        var refused = post("/checkout", body, token).expect(400);
        assertEquals("PHONE_REQUIRED", refused.body().path("code").asString());
        db.update("update users set phone='+2348031234567' where email=?", "ada@example.test");
        db.update("update customer_addresses set phone='+2348031234567' where id=?", firstId);
    }

    @Test @Order(7) @DisplayName("A new checkout address can be saved to the book")
    void savesInline() {
        int before = get("/addresses", token).expect(200).body().path("items").size();
        var body = order(variant, 1);
        body.put("saveAddress", true);
        body.put("delivery", map("country", "Nigeria", "state", "Lagos", "city", "Ikeja", "address", "5 Allen Avenue",
                "recipientFirstName", "Ada", "recipientLastName", "Obi", "phone", "08031234567", "landmark", "Opposite the bank"));
        post("/checkout", body, token).expect(201);
        assertEquals(before + 1, get("/addresses", token).expect(200).body().path("items").size());
    }

    @Test @Order(8) @DisplayName("Deleting the default promotes another address")
    void deletesDefault() {
        delete("/addresses/" + secondId, token).expect(204);
        var items = get("/addresses", token).expect(200).body().path("items");
        assertTrue(items.size() >= 1);
        assertEquals(1, items.findValues("isDefault").stream().filter(n -> n.asBoolean()).count());
        patch("/addresses/" + firstId, Map.of("address", "12 Admiralty Way"), token).expect(200);
    }

    private static Map<String, Object> address(String first, String last, String phone, String city, boolean ignored) {
        return map("recipientFirstName", first, "recipientLastName", last, "phone", phone, "whatsappNumber", "08039876543",
                "state", "Lagos", "city", city, "address", "12 Admiralty Way", "landmark", "Blue gate");
    }
}
