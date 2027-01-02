package com.geezee.api.e2e.productadmin;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Managing products", purpose = "The owner creates, edits, publishes and unpublishes products, including ones that customers have already bought.")
class ProductAdminE2eTest extends ApiE2eTest {
    private String admin, id, first, second;

    private tools.jackson.databind.JsonNode product() { return get("/admin/products/" + id, admin).expect(200).body(); }
    private String variantId(String sku) {
        for (var v : product().path("variants")) if (v.path("sku").asString().equals(sku)) return v.path("id").asString();
        return null;
    }

    @Test @Order(1) @DisplayName("Draft is saved and stays off the shop")
    void createsDraft() {
        admin = adminToken();
        id = post("/admin/products", product("amber", "draft"), admin).expect(201).body().path("id").asString();
        get("/products/amber").expect(404);
    }

    @Test @Order(2) @DisplayName("Publishing needs a priced variant")
    void publishRules() {
        patch("/admin/products/" + id, Map.of("status", "published"), admin).expect(400);
        patch("/admin/products/" + id, map("status", "published", "variants", List.of(variant("amber-18", 0, 2))), admin).expect(400);
    }

    @Test @Order(3) @DisplayName("Publishing with variants puts it on the shop")
    void publishes() {
        patch("/admin/products/" + id, map("status", "published", "variants",
                List.of(variant("amber-18", 10_000_000, 5), variant("amber-20", 12_000_000, 5))), admin).expect(200);
        first = variantId("amber-18");
        second = variantId("amber-20");
        assertEquals(2, get("/products/amber").expect(200).body().path("variants").size());
    }

    @Test @Order(4) @DisplayName("Saving again keeps variant ids, so shoppers' bags still work")
    void keepsVariantIds() {
        patch("/admin/products/" + id, map("name", "Amber Wave", "variants",
                List.of(variant("amber-18", 11_000_000, 5), variant("amber-20", 12_000_000, 5))), admin).expect(200);
        assertEquals(first, variantId("amber-18"));
        assertEquals(second, variantId("amber-20"));
    }

    @Test @Order(5) @DisplayName("A product with an order can still be edited")
    void editsAfterSale() {
        post("/checkout", order(first, 1)).expect(201);
        var saved = patch("/admin/products/" + id, map("variants", List.of(variant("amber-18", 13_000_000, 9),
                variant("amber-20", 12_000_000, 5), variant("amber-22", 15_000_000, 1))), admin).expect(200).body();
        assertEquals(3, saved.path("variants").size());
        assertEquals(9, stock(first));
    }

    @Test @Order(6) @DisplayName("A variant can be renamed and cleared by id")
    void renamesSku() {
        patch("/admin/products/" + id, map("variants", List.of(
                map("id", first, "sku", "amber-18-new", "label", "18 new", "priceKobo", 13_000_000, "stock", 9),
                with(variant("amber-20", 12_000_000, 5), "id", second))), admin).expect(200);
        assertEquals(first, variantId("amber-18-new"));
        assertNull(db.queryForObject("select length from product_variants where id=?", String.class, first));
        assertNull(variantId("amber-22"), "left-out variant is removed");
    }

    @Test @Order(7) @DisplayName("A variant that was ordered cannot be removed")
    void keepsOrderedVariant() {
        patch("/admin/products/" + id, map("variants", List.of(variant("amber-20", 12_000_000, 5))), admin).expect(409);
        delete("/admin/products/" + id, admin).expect(409);
        assertEquals(2, product().path("variants").size(), "nothing changed");
    }

    @Test @Order(8) @DisplayName("Single-variant edits keep published products sellable")
    void variantEndpointsKeepRules() {
        patch("/admin/products/" + id + "/variants/" + second, Map.of("priceKobo", 0), admin).expect(400);
        post("/admin/products/" + id + "/variants", variant("amber-free", 0, 1), admin).expect(400);
        var only = post("/admin/products", product("single", "published", variant("single-18", 5_000_000, 1)), admin).expect(201).body();
        delete("/admin/products/" + only.path("id").asString() + "/variants/" + only.path("variants").get(0).path("id").asString(), admin).expect(400);
    }

    @Test @Order(9) @DisplayName("Only one variant is the default")
    void oneDefault() {
        patch("/admin/products/" + id + "/variants/" + second, Map.of("isDefault", true), admin).expect(200);
        assertEquals(List.of(second), db.queryForList("select id from product_variants where product_id=? and is_default", String.class, id));
    }

    @Test @Order(10) @DisplayName("Duplicate slug and duplicate SKU are refused")
    void uniqueness() {
        post("/admin/products", product("amber", "draft"), admin).expect(409);
        post("/admin/products", product("other", "draft", variant("amber-20", 1_000_000, 1)), admin).expect(409);
    }

    @Test @Order(11) @DisplayName("Photos can be added, reordered, captioned and removed")
    void media() {
        var upload = post("/admin/media/upload-url", Map.of("filename", "a.jpg", "contentType", "image/jpeg"), admin);
        assertTrue(upload.status() < 300, upload.text());
        assertTrue(post("/admin/media/upload-url", Map.of("filename", "a.mp4", "contentType", "video/mp4"), admin).expect(201).body().path("key").asString().endsWith(".mp4"));
        post("/admin/media/upload-url", Map.of("filename", "a.mov", "contentType", "video/quicktime"), admin).expect(400);
        String a = null, b = null;
        for (var name : List.of("a", "b")) {
            var media = post("/admin/products/" + id + "/media", map("url", "https://media.test/" + name + ".jpg", "sortOrder", name.equals("a") ? 0 : 1), admin)
                    .expect(201).body().path("media");
            if (name.equals("a")) a = media.get(0).path("id").asString(); else b = media.get(1).path("id").asString();
        }
        var ordered = put("/admin/products/" + id + "/media/order", Map.of("mediaIds", List.of(b, a)), admin).expect(200).body();
        assertEquals(b, ordered.path("media").get(0).path("id").asString());
        patch("/admin/products/" + id + "/media/" + a, Map.of("alt", "Side view"), admin).expect(200);
        assertEquals(1, delete("/admin/products/" + id + "/media/" + b, admin).expect(200).body().path("media").size());
        post("/admin/products/" + id + "/media", Map.of("url", "javascript:alert(1)"), admin).expect(400);
    }

    @Test @Order(12) @DisplayName("Unpublishing keeps prices and hides it from the shop")
    void unpublishes() {
        patch("/admin/products/" + id, Map.of("status", "draft"), admin).expect(200);
        get("/products/amber").expect(404);
        assertEquals(12_000_000, product().path("variants").get(0).path("priceKobo").asInt());
    }

    @Test @Order(13) @DisplayName("Coming soon needs a description and a collection, and shoppers do not see its price")
    void comingSoonRules() {
        post("/admin/products", with(product("soon-a", "coming_soon"), "description", ""), admin).expect(400);
        post("/admin/products", with(product("soon-b", "coming_soon"), "collectionSlugs", List.of()), admin).expect(400);
        post("/admin/products", product("soon-c", "coming_soon", variant("soon-c-18", 1_000_000, 0)), admin).expect(201);
        assertEquals(0, get("/products/soon-c").expect(200).body().path("variants").get(0).path("priceKobo").asInt());
        assertEquals(0, get("/products?minPriceKobo=900000&maxPriceKobo=1100000").expect(200).body().size());
        post("/admin/products", product("soon-d", "coming_soon"), admin).expect(201);
    }

    @Test @Order(14) @DisplayName("Saving a product does not put pieces sold in the meantime back on sale")
    void keepsSalesMadeWhileEditing() {
        var made = post("/admin/products", product("busy", "published", variant("busy-18", 5_000_000, 5)), admin).expect(201).body();
        var path = "/admin/products/" + made.path("id").asString();
        var variantId = made.path("variants").get(0).path("id").asString();
        var opened = with(variant("busy-18", 5_000_000, 5), "id", variantId, "expectedStock", 5);
        post("/checkout", order(variantId, 2)).expect(201);
        patch(path, map("name", "Busy bob", "variants", List.of(opened)), admin).expect(200);
        assertEquals(3, stock(variantId));
        var refused = patch(path, map("variants", List.of(with(opened, "stock", 10))), admin).expect(409);
        assertTrue(refused.message().contains("changed to 3"), refused.message());
        patch(path, map("variants", List.of(with(opened, "stock", 10, "expectedStock", 3))), admin).expect(200);
        assertEquals(10, stock(variantId));
    }

    @Test @Order(15) @DisplayName("An unsold product can be deleted")
    void deletes() {
        var draft = post("/admin/products", product("mistake", "draft"), admin).expect(201).body().path("id").asString();
        delete("/admin/products/" + draft, admin).expect(200);
        get("/admin/products/" + draft, admin).expect(404);
    }
}
