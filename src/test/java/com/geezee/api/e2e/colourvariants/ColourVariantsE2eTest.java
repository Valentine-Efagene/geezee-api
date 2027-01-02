package com.geezee.api.e2e.colourvariants;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Colour options", purpose = "One product comes in several colours, each with its own price, stock and photos, and the colour follows it into the order.")
class ColourVariantsE2eTest extends ApiE2eTest {
    private String admin, id, plain;
    private int photos;

    private JsonNode saved() { return get("/admin/products/" + id, admin).expect(200).body(); }
    private JsonNode shop(String slug) { return get("/products/" + slug).expect(200).body(); }
    private List<String> filtered(String query) { return texts(get("/products?" + query).expect(200).body(), "slug"); }
    private static List<String> texts(JsonNode list, String field) {
        return StreamSupport.stream(list.spliterator(), false).map(n -> field == null ? n.asString() : n.path(field).asString("null")).toList();
    }
    private JsonNode option(String sku) {
        return StreamSupport.stream(saved().path("variants").spliterator(), false).filter(v -> v.path("sku").asString().equals(sku)).findFirst().orElseThrow();
    }
    private static Map<String, Object> in(String colour, String sku, int price, int stock) {
        return with(variant(sku, price, stock), "colour", colour, "label", "18 inches");
    }
    private void photo(String product, String name, String colour) {
        post("/admin/products/" + product + "/media", map("url", "https://cdn.test/" + name + ".jpg", "alt", name, "colour", colour, "sortOrder", photos++), admin).expect(201);
    }

    @Test @Order(1) @DisplayName("Options in different colours keep their own price and stock. One without a colour gets the main one")
    void addColours() {
        admin = adminToken();
        plain = post("/admin/products", product("plain", "published", variant("plain-18", 5_000_000, 4)), admin).expect(201).body().path("id").asString();
        id = post("/admin/products", with(product("amber", "published", variant("amber-main", 9_000_000, 3), in("Black", "amber-black", 9_500_000, 0),
                in("black", "amber-black-20", 12_000_000, 5)), "colour", "Brown"), admin).expect(201).body().path("id").asString();
        assertEquals("Brown", option("amber-main").path("colour").asString());
        assertEquals("Black", option("amber-black-20").path("colour").asString(), "one spelling of each colour");
        assertEquals(9_500_000, option("amber-black").path("priceKobo").asInt());
        assertEquals(5, option("amber-black-20").path("stock").asInt());
        assertEquals("Black · 18 inches", option("amber-black").path("optionLabel").asString());
        assertEquals("PLAIN-18", shop("plain").path("variants").get(0).path("optionLabel").asString(), "one colour is not named");
        assertEquals(List.of("Brown", "Black"), texts(shop("amber").path("colours"), null));
        assertEquals("Brown", shop("amber").path("colour").asString());
        patch("/admin/products/" + id + "/variants/" + option("amber-black").path("id").asString(), map("colour", ""), admin).expect(400);
    }

    @Test @Order(2) @DisplayName("Photos belong to a colour or to all of them, and can be moved")
    void photos() {
        photo(id, "brown", "Brown"); photo(id, "wrong", "Brown"); photo(id, "chart", null);
        var wrong = saved().path("media").get(1).path("id").asString();
        assertEquals("Black", patch("/admin/products/" + id + "/media/" + wrong, map("colour", "Black"), admin).expect(200).body()
                .path("media").get(1).path("colour").asString());
        assertEquals(List.of("Brown", "Black", "null"), texts(shop("amber").path("media"), "colour"));
        patch("/admin/products/" + id + "/media/" + wrong, map("alt", "Black, side"), admin).expect(200);
        assertEquals("Black", saved().path("media").get(1).path("colour").asString(), "another change leaves the colour alone");
        patch("/admin/products/" + id + "/media/" + wrong, Map.of(), admin).expect(400);
    }

    @Test @Order(3) @DisplayName("The colour filter finds a piece by any colour it comes in, shows that colour's photo, and one option must match everything")
    void filter() {
        assertEquals(List.of("amber"), filtered("colour=Black"));
        assertEquals(List.of("amber"), filtered("colour=Brown"));
        assertEquals(List.of("plain"), filtered("colour=1B"));
        assertEquals("https://cdn.test/wrong.jpg", get("/products?colour=Black").body().get(0).path("imageUrl").asString());
        assertEquals("https://cdn.test/brown.jpg", get("/products?colour=Brown").body().get(0).path("imageUrl").asString());
        assertEquals(List.of("Brown", "Black"), texts(get("/products?colour=Black").body().get(0).path("colours"), null));
        assertEquals(List.of(), filtered("colour=Black&maxPriceKobo=9000000"), "only the brown one is that cheap");
        assertEquals(List.of("amber"), filtered("colour=Black&availability=published"));
        assertEquals(List.of(), filtered("colour=Black&availability=published&maxPriceKobo=10000000"), "that black one is sold out");
        assertEquals(2, filtered("availability=published").size());
    }

    @Test @Order(4) @DisplayName("The colour and its photo are kept on the order and in the emails, even after the product changes")
    void order() {
        var black = option("amber-black-20").path("id").asString();
        var placed = post("/checkout", order(black, 1)).expect(201).body();
        assertEquals(4, stock(black));
        assertEquals(3, option("amber-main").path("stock").asInt());
        providers.mails.clear();
        webhook("charge.success", "success", placed.path("paystackReference").asString(), 12_000_000 + DELIVERY_FEE, 81, null).expect(200);
        var mail = providers.mails.stream().filter(m -> m.to().equals("ada@example.test")).findFirst().orElseThrow();
        assertTrue(mail.html().contains("Wig amber — Black · 18 inches") && mail.html().contains("src=\"https://cdn.test/wrong.jpg\""), mail.html());
        assertTrue(mail.text().contains("Black · 18 inches"), mail.text());
        delete("/admin/products/" + id + "/media/" + saved().path("media").get(1).path("id").asString(), admin).expect(200);
        for (var item : List.of(get("/admin/orders/" + placed.path("orderId").asString(), admin).expect(200).body().path("items").get(0),
                post("/orders/view", map("reference", placed.path("orderId").asString(), "phone", "08031234567")).expect(200).body().path("items").get(0))) {
            assertEquals("Black", item.path("colour").asString());
            assertEquals("https://cdn.test/wrong.jpg", item.path("imageUrl").asString());
            assertEquals("Black · 18 inches", item.path("variantLabel").asString());
        }
    }

    @Test @Order(5) @DisplayName("Renaming the main colour takes its options and photos along. A colour no longer sold gives its photos to all")
    void rename() {
        photo(id, "black", "Black");
        patch("/admin/products/" + id, map("colour", "Chestnut"), admin).expect(200);
        assertEquals("Chestnut", option("amber-main").path("colour").asString());
        assertEquals(List.of("Chestnut", "null", "Black"), texts(saved().path("media"), "colour"));

        // Black becomes the main colour, while the other option stays chestnut.
        var variants = StreamSupport.stream(saved().path("variants").spliterator(), false).map(v -> map("id", v.path("id").asString(),
                "sku", v.path("sku").asString(), "label", v.path("label").asString(), "priceKobo", v.path("priceKobo").asInt(), "colour", v.path("colour").asString())).toList();
        patch("/admin/products/" + id, map("colour", "Black", "variants", variants), admin).expect(200);
        assertEquals("Chestnut", option("amber-main").path("colour").asString());
        assertEquals(List.of("Chestnut", "null", "Black"), texts(saved().path("media"), "colour"));
        assertEquals(List.of("Black", "Chestnut"), texts(shop("amber").path("colours"), null));

        delete("/admin/products/" + id + "/variants/" + option("amber-main").path("id").asString(), admin).expect(200);
        assertEquals(List.of("null", "null", "Black"), texts(saved().path("media"), "colour"));
        assertEquals(List.of(), filtered("colour=Chestnut"));
    }

    @Test @Order(6) @DisplayName("An editor that knows nothing of colours can still save a product")
    void olderEditor() {
        var before = get("/admin/products/" + plain, admin).expect(200).body().path("variants").get(0);
        var row = with(variant("plain-18", 6_000_000, 4), "id", before.path("id").asString());
        patch("/admin/products/" + plain, map("colour", "Natural", "variants", List.of(row, variant("plain-20", 7_000_000, 1))), admin).expect(200);
        assertEquals(List.of("Natural"), texts(shop("plain").path("colours"), null));
        assertEquals(List.of("plain"), filtered("colour=Natural"));
        assertEquals(List.of(), filtered("colour=1B"));
    }
}
