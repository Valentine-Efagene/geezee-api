package com.geezee.api.e2e.catalogbrowse;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Browsing the catalogue", purpose = "Guests list, filter, sort and open products. Drafts stay hidden and odd filter values never break the shop.")
class CatalogBrowseE2eTest extends ApiE2eTest {
    @BeforeAll
    void seed() {
        var admin = adminToken();
        post("/admin/products", product("cheap-wavy", "published", variant("cw-18", 9_000_000, 3)), admin).expect(201);
        post("/admin/products", with(product("dear-straight", "published", variant("ds-18", 25_000_000, 1), with(variant("ds-20", 30_000_000, 0), "length", "20\"")),
                "texture", "straight", "laceType", "5x5", "colour", "Blonde", "collectionSlugs", List.of("elite"), "isNewSeason", true), admin).expect(201);
        post("/admin/products", product("sold-out", "published", variant("so-18", 15_000_000, 0)), admin).expect(201);
        post("/admin/products", product("soon", "coming_soon"), admin).expect(201);
        post("/admin/products", product("secret", "draft"), admin).expect(201);
    }

    private List<String> slugs(String query) { return get("/products" + query).expect(200).body().findValuesAsString("slug"); }

    @Test @Order(1) @DisplayName("Listing shows published and coming-soon products, never drafts")
    void lists() {
        assertEquals(List.of("cheap-wavy", "dear-straight", "sold-out", "soon"), slugs("").stream().sorted().toList());
        get("/products/secret").expect(404);
    }

    @Test @Order(2) @DisplayName("Texture filter returns matching products")
    void texture() { assertEquals(List.of("dear-straight"), slugs("?texture=straight")); }

    @Test @Order(3) @DisplayName("Lace filter returns matching products")
    void lace() { assertEquals(List.of("dear-straight"), slugs("?lace=5x5")); }

    @Test @Order(4) @DisplayName("Availability filter separates what can be bought now from coming soon, without sold-out pieces")
    void availability() {
        assertEquals(List.of("soon"), slugs("?availability=coming_soon"));
        assertEquals(List.of("cheap-wavy", "dear-straight"), slugs("?availability=published").stream().sorted().toList());
    }

    @Test @Order(5) @DisplayName("Colour and collection filters combine")
    void colourAndCollection() {
        assertEquals(List.of("dear-straight"), slugs("?colour=Blonde&collection=elite"));
        assertEquals(List.of(), slugs("?colour=Blonde&collection=classic"));
    }

    @Test @Order(6) @DisplayName("Unknown filter values return an empty list")
    void unknownFilters() {
        assertEquals(List.of(), slugs("?texture=kinky"));
        assertEquals(List.of(), slugs("?lace=99x99"));
        assertEquals(List.of(), slugs("?collection=missing"));
    }

    @Test @Order(7) @DisplayName("Price sort works both ways, with unpriced pieces last")
    void sorts() {
        assertEquals(List.of("cheap-wavy", "sold-out", "dear-straight", "soon"), slugs("?sort=price_asc"));
        assertEquals(List.of("dear-straight", "sold-out", "cheap-wavy", "soon"), slugs("?sort=price_desc"));
    }

    @Test @Order(8) @DisplayName("Price sort with no matches returns an empty list")
    void sortsNothing() { assertEquals(List.of(), slugs("?colour=Pink&sort=price_asc")); }

    @Test @Order(9) @DisplayName("Cards carry price range and stock")
    void cards() {
        for (var card : get("/products").expect(200).body()) {
            if (card.path("slug").asString().equals("dear-straight")) {
                assertEquals(25_000_000, card.path("priceKobo").asInt());
                assertEquals(30_000_000, card.path("maxPriceKobo").asInt());
                assertTrue(card.path("inStock").asBoolean());
            }
            if (card.path("slug").asString().equals("sold-out")) assertFalse(card.path("inStock").asBoolean());
        }
    }

    @Test @Order(10) @DisplayName("Product page data has its variants and collections")
    void detail() {
        var product = get("/products/dear-straight").expect(200).body();
        assertEquals(2, product.path("variants").size());
        assertEquals("elite", product.path("collectionSlugs").get(0).asString());
        get("/products/no-such-piece").expect(404);
    }

    @Test @Order(11) @DisplayName("Home and collections load for guests")
    void home() {
        assertTrue(get("/home").expect(200).text().contains("dear-straight"));
        assertEquals(List.of("classic", "elite"), get("/collections").expect(200).body().findValuesAsString("slug"));
    }

    @Test @Order(12) @DisplayName("Length and price filters look for one option that matches both")
    void lengthAndPrice() {
        assertEquals(List.of("cheap-wavy", "dear-straight", "sold-out"), slugs("?length=18").stream().sorted().toList());
        assertEquals(List.of("cheap-wavy"), slugs("?maxPriceKobo=10000000"));
        assertEquals(List.of("dear-straight"), slugs("?length=20&minPriceKobo=26000000"));
        assertEquals(List.of(), slugs("?length=20&maxPriceKobo=26000000"));
        assertEquals(List.of(), slugs("?length=99"));
        assertEquals(List.of(), slugs("?length=long"));
        assertEquals(List.of(), slugs("?minPriceKobo=5&maxPriceKobo=1"));
    }

    @Test @Order(13) @DisplayName("The filters offer the lengths and prices the shop has, however lengths were typed")
    void filterChoices() {
        db.update("update product_variants set length='20 inches' where sku='ds-20'");
        db.update("update product_variants set length=null,label='HD 13x6 22\" 250%' where sku='so-18'");
        var filters = get("/catalog/filters").expect(200).body();
        assertEquals("[18,20,22]", filters.path("lengths").toString());
        assertEquals(9_000_000, filters.path("minPriceKobo").asInt());
        assertEquals(30_000_000, filters.path("maxPriceKobo").asInt());
        assertEquals(List.of("sold-out"), slugs("?length=22"));
        assertEquals(List.of("dear-straight"), slugs("?length=20"));
    }
}
