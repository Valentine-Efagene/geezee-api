package com.geezee.api.e2e.wishlist;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Wishlist", purpose = "Shoppers keep pieces for later. Guests' lists join the account when they sign in, and nobody sees anyone else's.")
class WishlistE2eTest extends ApiE2eTest {
    private String admin, ada, wavy, straight;

    @BeforeAll
    void seed() {
        admin = adminToken();
        ada = signUp("ada@example.test").path("accessToken").asString();
        wavy = post("/admin/products", product("wavy", "published", variant("w-18", 9_000_000, 3)), admin).expect(201).body().path("id").asString();
        straight = post("/admin/products", product("straight", "published", variant("s-18", 9_000_000, 0)), admin).expect(201).body().path("id").asString();
    }

    @Test @Order(1) @DisplayName("Needs an account")
    void needsAccount() {
        get("/wishlist").expect(401);
        post("/wishlist", map("productIds", List.of(wavy))).expect(401);
        delete("/wishlist/" + wavy, null).expect(401);
    }

    @Test @Order(2) @DisplayName("Adding a guest's list keeps what was there, ignoring repeats and pieces that no longer exist")
    void merges() {
        post("/wishlist", map("productIds", List.of(wavy)), ada).expect(200);
        var list = post("/wishlist", map("productIds", List.of(wavy, straight, "gone")), ada).expect(200).body();
        assertEquals(List.of("straight", "wavy"), list.findValuesAsString("slug").stream().sorted().toList());
        assertEquals(2, get("/wishlist", ada).expect(200).body().size());
    }

    @Test @Order(3) @DisplayName("Another shopper's list is separate")
    void isPrivate() { assertEquals(0, get("/wishlist", signUp("ben@example.test").path("accessToken").asString()).expect(200).body().size()); }

    @Test @Order(4) @DisplayName("A piece taken off sale is hidden, and comes back when it returns")
    void hidden() {
        patch("/admin/products/" + wavy, map("status", "draft"), admin).expect(200);
        assertEquals(List.of("straight"), get("/wishlist", ada).expect(200).body().findValuesAsString("slug"));
        patch("/admin/products/" + wavy, map("status", "published"), admin).expect(200);
        assertEquals(2, get("/wishlist", ada).expect(200).body().size());
    }

    @Test @Order(5) @DisplayName("Removing takes off one piece")
    void removes() { assertEquals(List.of("wavy"), delete("/wishlist/" + straight, ada).expect(200).body().findValuesAsString("slug")); }

    @Test @Order(6) @DisplayName("Guests can load the cards for the pieces in their browser, never drafts")
    void guests() {
        patch("/admin/products/" + straight, map("status", "draft"), admin).expect(200);
        assertEquals(List.of("wavy"), get("/products?ids=" + wavy + "," + straight + ",gone").expect(200).body().findValuesAsString("slug"));
        assertEquals(0, get("/products?ids=gone").expect(200).body().size());
    }
}
