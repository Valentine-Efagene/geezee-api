package com.geezee.api.e2e.storesettings;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Store settings and delivery areas", purpose = "The owner's contact details and delivery fee reach the storefront, and checkout offers only served areas.")
class StoreSettingsE2eTest extends ApiE2eTest {
    private String admin;

    @Test @Order(1) @DisplayName("Service reports healthy with its database")
    void healthy() {
        get("/health/live").expect(200);
        get("/health/ready").expect(200);
    }

    @Test @Order(2) @DisplayName("Saved contact details appear on the storefront")
    void savesContact() {
        admin = adminToken();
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
        assertTrue(get("/settings/store").expect(200).body().path("instagramUrl").isNull());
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
}
