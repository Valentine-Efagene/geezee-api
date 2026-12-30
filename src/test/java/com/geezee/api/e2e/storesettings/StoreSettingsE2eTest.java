package com.geezee.api.e2e.storesettings;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Store settings and delivery areas", purpose = "The owner's contact details and delivery fee reach the storefront, and checkout offers only served areas.")
class StoreSettingsE2eTest extends ApiE2eTest {
    private String admin;
    private String wig;

    @Test @Order(1) @DisplayName("Service reports healthy with its database")
    void healthy() {
        get("/health/live").expect(200);
        get("/health/ready").expect(200);
    }

    @Test @Order(2) @DisplayName("Saved contact details appear on the storefront")
    void savesContact() {
        admin = adminToken();
        var defaults = get("/settings/store").expect(200).body();
        assertEquals("Geezeehairs@gmail.com", defaults.path("contactEmail").asText());
        assertEquals("https://www.instagram.com/geezeehairs/", defaults.path("instagramUrl").asText());
        assertTrue(defaults.path("contactPhone").isNull());
        assertTrue(defaults.path("whatsappNumber").isNull());
        patch("/admin/settings", map("whatsappNumber", "+2348031234567", "contactEmail", "hi@geezee.test", "instagramUrl", "https://instagram.com/geezee"), admin).expect(200);
        var store = get("/settings/store").expect(200).body();
        assertEquals("https://wa.me/2348031234567", store.path("whatsappUrl").asText());
        assertEquals("hi@geezee.test", store.path("contactEmail").asText());
    }

    @Test @Order(3) @DisplayName("Private settings stay out of the public response")
    void hidesPrivate() {
        patch("/admin/settings", map("geonamesUsername", "geo-user"), admin).expect(200);
        assertFalse(get("/settings/store").expect(200).text().contains("geo-user"));
    }

    @Test @Order(4) @DisplayName("Clearing a field removes it")
    void clears() {
        patch("/admin/settings", map("instagramUrl", ""), admin).expect(200);
        assertEquals("https://www.instagram.com/geezeehairs/", get("/settings/store").expect(200).body().path("instagramUrl").asText());
    }

    @Test @Order(5) @DisplayName("Bad values are refused, including script links")
    void validates() {
        patch("/admin/settings", map("contactEmail", "nope"), admin).expect(400);
        patch("/admin/settings", map("whatsappNumber", "call me"), admin).expect(400);
        patch("/admin/settings", map("defaultDeliveryFeeKobo", -1), admin).expect(400);
        patch("/admin/settings", map("instagramUrl", "javascript:alert(1)"), admin).expect(400);
    }

    @Test @Order(6) @DisplayName("A new delivery fee applies to the next checkout")
    void changesFee() {
        patch("/admin/settings", map("defaultDeliveryFeeKobo", 500_000), admin).expect(200);
        assertEquals(500_000, get("/settings/checkout").expect(200).body().path("defaultDeliveryFeeKobo").asInt());
        var variant = post("/admin/products", product("wig", "published", variant("wig-18", 1_000_000, 2)), admin).expect(201)
                .body().path("variants").get(0).path("id").asText();
        assertEquals(1_500_000, post("/checkout", order(variant, 1)).expect(201).body().path("totalKobo").asInt());
    }

    @Test @Order(7) @DisplayName("States and their areas load for the checkout form")
    void areas() {
        assertEquals(List.of("Lagos", "Oyo"), get("/geo/NG/states").expect(200).body().path("items").findValuesAsText("name"));
        assertEquals(List.of("Ikeja", "Lekki"), get("/geo/NG/LA/cities").expect(200).body().path("items").findValuesAsText("name"));
        get("/geo/NG/XX/cities").expect(400);
    }

    @Test @Order(8) @DisplayName("Each state can have its own delivery fee, and the rest use the default")
    void stateFees() {
        var saved = patch("/admin/settings", map("stateDeliveryFees", List.of(map("code", "LA", "feeKobo", 200_000))), admin).expect(200).body();
        assertEquals(200_000, saved.path("stateDeliveryFees").get(0).path("feeKobo").asInt());
        assertTrue(saved.path("stateDeliveryFees").get(1).path("feeKobo").isNull());
        assertEquals(200_000, get("/geo/NG/states").expect(200).body().path("items").get(0).path("deliveryFeeKobo").asInt());
        wig = post("/admin/products", product("bob", "published", variant("bob-18", 1_000_000, 3)), admin).expect(201)
                .body().path("variants").get(0).path("id").asText();
        assertEquals(1_200_000, total(to("Lagos", "Lekki")));
        assertEquals(1_500_000, total(to("Oyo", "Ibadan")));
    }

    @Test @Order(9) @DisplayName("Changing state before paying charges the new state's fee and holds one piece, not two")
    void changesState() {
        int before = stock(wig);
        var body = to("Lagos", "Lekki");
        var first = post("/checkout", body).expect(201).body();
        body.put("delivery", address("Oyo", "Ibadan"));
        var second = post("/checkout", body).expect(201).body();
        assertEquals(1_500_000, second.path("totalKobo").asInt());
        assertNotEquals(first.path("orderId").asText(), second.path("orderId").asText());
        assertEquals("cancelled", orderStatus(first.path("orderId").asText()));
        assertEquals(before - 1, stock(wig));

        // The shop changing its fee does not change an order already placed.
        patch("/admin/settings", map("stateDeliveryFees", List.of(map("code", "OY", "feeKobo", 900_000))), admin).expect(200);
        var again = post("/checkout", body).expect(201).body();
        assertEquals(second.path("orderId").asText(), again.path("orderId").asText());
        assertEquals(1_500_000, again.path("totalKobo").asInt());
    }

    @Test @Order(10) @DisplayName("A state can deliver free or go back to the default, and a bad fee saves nothing")
    void clearsStateFee() {
        db.update("update product_variants set stock=5 where id=?", wig);
        patch("/admin/settings", map("stateDeliveryFees", List.of(map("code", "LA", "feeKobo", 0), map("code", "OY", "feeKobo", null))), admin).expect(200);
        assertEquals(1_000_000, total(to("Lagos", "Lekki")));
        assertEquals(1_500_000, total(to("Oyo", "Ibadan")));
        for (var bad : List.of(map("code", "LA", "feeKobo", -1), map("code", "LA", "feeKobo", 10.5), map("code", "LA"), map("code", "XX", "feeKobo", 1)))
            patch("/admin/settings", map("defaultDeliveryFeeKobo", 1, "stateDeliveryFees", List.of(bad)), admin).expect(400);
        assertEquals(500_000, get("/settings/checkout").expect(200).body().path("defaultDeliveryFeeKobo").asInt());
        assertEquals(0, get("/geo/NG/states").expect(200).body().path("items").get(0).path("deliveryFeeKobo").asInt());
    }

    @Test @Order(11) @DisplayName("The number of wrong delivery codes allowed starts at 5 and stays from 3 to 20")
    void deliveryCodeAttempts() {
        assertEquals(5, get("/admin/settings", admin).expect(200).body().path("deliveryCodeMaxAttempts").asInt());
        for (var bad : java.util.Arrays.asList(2, 21, 5.5, null)) patch("/admin/settings", map("deliveryCodeMaxAttempts", bad), admin).expect(400);
        assertEquals(7, patch("/admin/settings", map("deliveryCodeMaxAttempts", 7), admin).expect(200).body().path("deliveryCodeMaxAttempts").asInt());
        patch("/admin/settings", map("contactPhone", "+2348031234567"), admin).expect(200);
        assertEquals(7, get("/admin/settings", admin).expect(200).body().path("deliveryCodeMaxAttempts").asInt());
        assertFalse(get("/settings/checkout").expect(200).text().contains("deliveryCode"));
    }

    @Test @Order(12) @DisplayName("The size guide is empty until the owner writes it, then shoppers see their words")
    void sizeGuide() {
        assertTrue(get("/settings/store").expect(200).body().path("sizeGuide").path("length").isNull());
        patch("/admin/settings", map("lengthGuide", " Our words on length ", "capSizeGuide", "Our words on caps"), admin).expect(200);
        var guide = get("/settings/store").expect(200).body().path("sizeGuide");
        assertEquals("Our words on length", guide.path("length").asText());
        assertEquals("Our words on caps", guide.path("capSize").asText());
        assertTrue(guide.path("density").isNull());
        patch("/admin/settings", map("lengthGuide", ""), admin).expect(200);
        assertTrue(get("/admin/settings", admin).expect(200).body().path("sizeGuide").path("length").isNull());
        patch("/admin/settings", map("lengthGuide", "x".repeat(2001)), admin).expect(400);
    }

    private JsonNode page(String slug) {
        return StreamSupport.stream(get("/settings/store").expect(200).body().path("content").path("pages").spliterator(), false)
                .filter(p -> p.path("slug").asText().equals(slug)).findFirst().orElseThrow();
    }
    private void savePage(Object... fields) { patch("/admin/settings", map("pages", List.of(map(fields))), admin).expect(200); }

    @Test @Order(13) @DisplayName("Pages and texture tiles start with the words the shop already had")
    void seededContent() {
        assertTrue(page("faq").path("body").asText().contains("<h2>What is the delivery code?</h2>\n<p>A four-digit code"));
        assertTrue(page("faq").path("body").asText().contains("<a href=\"/policies/shipping-delivery\">Shipping &amp; delivery</a>"));
        assertEquals("", page("about").path("body").asText());
        assertEquals("Geezee Hairs — premium wigs and lace units from Nigeria.", page("about").path("summary").asText());
        assertEquals("2026-12-25", page("shipping-delivery").path("updatedOn").asText());
        assertTrue(page("shipping-delivery").path("body").asText().contains("{{deliveryTimes}}"));
        assertEquals("2025-11-29", page("privacy").path("updatedOn").asText());
        var tiles = get("/settings/store").expect(200).body().path("content").path("textureTiles");
        assertEquals(List.of("straight", "wavy", "curly"), tiles.findValuesAsText("texture"));
        assertEquals("Soft glam from lob to mid-chest.", tiles.get(1).path("description").asText());
        assertTrue(tiles.get(1).path("imageUrl").isNull());
    }

    @Test @Order(14) @DisplayName("A changed policy is dated today, unless the owner gives a date. Saving the same words keeps the date")
    void policyDates() {
        String today = LocalDate.now(ZoneId.of("Africa/Lagos")).toString();
        savePage("slug", "privacy", "body", page("privacy").path("body").asText());
        assertEquals("2025-11-29", page("privacy").path("updatedOn").asText());
        savePage("slug", "privacy", "body", "<h2>New</h2><p>Our new words</p>");
        assertEquals(today, page("privacy").path("updatedOn").asText());
        assertEquals("<h2>New</h2><p>Our new words</p>", page("privacy").path("body").asText());
        savePage("slug", "privacy", "body", "<p>Newer</p>", "updatedOn", "2026-01-15");
        assertEquals("2026-01-15", page("privacy").path("updatedOn").asText());
        savePage("slug", "terms", "updatedOn", "2026-02-01");
        assertEquals("2026-02-01", page("terms").path("updatedOn").asText());
        assertTrue(page("terms").path("body").asText().startsWith("<h2>Agreement</h2>"));
        for (var bad : List.of(map("slug", "privacy", "updatedOn", "2999-01-01"), map("slug", "privacy", "updatedOn", "soon"), map("slug", "nope", "body", "x"),
                map("slug", "privacy", "body", "<p> </p>"), map("slug", "privacy", "summary", " "), map("body", "x"), map("slug", "privacy", "body", 5)))
            patch("/admin/settings", map("pages", List.of(bad)), admin).expect(400);
        assertEquals("<p>Newer</p>", page("privacy").path("body").asText());
    }

    @Test @Order(15) @DisplayName("Scripts, event handlers and unsafe links are removed, even from text that got into the database another way")
    void unsafeText() {
        savePage("slug", "about", "body", "<h1 onclick=\"steal()\">Us</h1><div style=\"x\">Hi <b>there</b><script>steal()</script><img src=x onerror=steal()></div>"
                + "<p><a href=\"javascript:steal()\">bad</a> <a href=\"/shop\" onmouseover=\"steal()\">good</a></p><iframe src=\"https://x.test\"></iframe>");
        String clean = "<h2>Us</h2><p>Hi <b>there</b></p><p><a>bad</a> <a href=\"/shop\">good</a></p>";
        assertEquals(clean, page("about").path("body").asText());
        assertEquals(clean, db.queryForObject("select body from shop_pages where slug='about'", String.class));
        db.update("update shop_pages set body='<p onclick=\"steal()\">Hi</p><script>steal()</script>' where slug='about'");
        assertEquals("<p>Hi</p>", page("about").path("body").asText());
    }

    @Test @Order(16) @DisplayName("A texture tile takes an uploaded picture, a description and words, and nothing from another site")
    void tiles() {
        String photo = "https://media.test/products/e2e/one.jpg";
        var tile = map("texture", "wavy", "imageUrl", photo, "alt", "Long wavy wig", "description", "Our words");
        patch("/admin/settings", map("textureTiles", List.of(tile)), admin).expect(200);
        patch("/admin/settings", map("textureTiles", List.of(with(tile, "description", ""))), admin).expect(200);
        var saved = get("/settings/store").expect(200).body().path("content").path("textureTiles");
        assertEquals(photo, saved.get(1).path("imageUrl").asText());
        assertEquals("Long wavy wig", saved.get(1).path("alt").asText());
        assertEquals("", saved.get(1).path("description").asText());
        assertEquals("Straight", saved.get(0).path("alt").asText());
        for (var bad : List.of(with(tile, "imageUrl", "https://elsewhere.test/a.jpg"), with(tile, "alt", " "), with(tile, "texture", "kinky")))
            patch("/admin/settings", map("textureTiles", List.of(bad)), admin).expect(400);
    }

    @Test @Order(17) @DisplayName("Only an admin can change shop content")
    void contentIsForAdmins() {
        var change = map("pages", List.of(map("slug", "about", "body", "<p>Hacked</p>")));
        patch("/admin/settings", change, signUp("shopper@example.test").path("accessToken").asText()).expect(403);
        patch("/admin/settings", change, null).expect(401);
        assertEquals("<p>Hi</p>", page("about").path("body").asText());
    }

    @Test @Order(18) @DisplayName("Return rules start with the policy's own conditions and no restocking fee, and only an admin can change them")
    void returnRules() {
        var rules = get("/settings/store").expect(200).body().path("returnRules");
        assertTrue(rules.path("restockingPercent").isNull());
        assertEquals("[\"Opened, worn, installed, or customised units\",\"Items marked final sale\"]", rules.path("exclusions").toString());
        var policy = page("returns").path("body").asText();
        for (var live : List.of("<p>{{returnExclusions}}</p>", "a {{restockingFee}} to", "<p>{{messageUs}} or reply")) assertTrue(policy.contains(live), live);
        assertFalse(policy.contains("WhatsApp"));

        patch("/admin/settings", map("restockingPercent", 12.5, "returnExclusions", " Worn \n\nCut "), admin).expect(200);
        rules = get("/admin/settings", admin).expect(200).body().path("returnRules");
        assertEquals(12.5, rules.path("restockingPercent").asDouble());
        assertEquals("[\"Worn\",\"Cut\"]", rules.path("exclusions").toString());
        for (var bad : List.of(map("restockingPercent", 101), map("restockingPercent", -1), map("restockingPercent", "10"), map("returnExclusions", " ")))
            patch("/admin/settings", bad, admin).expect(400);
        patch("/admin/settings", map("restockingPercent", 5), null).expect(401);
        patch("/admin/settings", map("restockingPercent", null), admin).expect(200);
        assertTrue(get("/settings/store").expect(200).body().path("returnRules").path("restockingPercent").isNull());
    }

    private int total(Map<String, Object> order) { return post("/checkout", order).expect(201).body().path("totalKobo").asInt(); }

    private Map<String, Object> to(String state, String city) {
        var body = order(wig, 1);
        body.put("delivery", address(state, city));
        return body;
    }

    private static Map<String, Object> address(String state, String city) {
        return map("country", "Nigeria", "state", state, "city", city, "address", "12 Main Road");
    }
}
