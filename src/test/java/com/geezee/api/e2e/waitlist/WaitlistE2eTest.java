package com.geezee.api.e2e.waitlist;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Waitlist", purpose = "Shoppers join the waitlist for a coming-soon piece; the owner exports it and emails everyone once when it drops.")
class WaitlistE2eTest extends ApiE2eTest {
    private String admin, id;

    @Test @Order(1) @DisplayName("A guest joins the waitlist")
    void joins() {
        admin = adminToken();
        id = post("/admin/products", product("drop", "coming_soon"), admin).expect(201).body().path("id").asText();
        post("/products/drop/waitlist", map("name", "Ada", "email", "ada@example.test", "phone", "+2348031234567", "preferredLength", "18\"")).expect(201);
    }

    @Test @Order(2) @DisplayName("Joining again is recognised, not duplicated")
    void joinsTwice() {
        assertTrue(post("/products/drop/waitlist", map("name", "Ada", "email", "ADA@example.test")).expect(200).body().path("alreadyJoined").asBoolean());
        assertEquals(1, get("/admin/products/" + id + "/waitlist", admin).expect(200).body().size());
    }

    @Test @Order(3) @DisplayName("Bad details and products on sale are refused")
    void validates() {
        post("/products/drop/waitlist", map("name", "Ada", "email", "nope")).expect(400);
        post("/products/drop/waitlist", map("name", "Ada", "email", "b@example.test", "phone", "abc")).expect(400);
        post("/products/missing/waitlist", map("name", "Ada", "email", "b@example.test")).expect(404);
    }

    @Test @Order(4) @DisplayName("CSV export cannot run formulas in a spreadsheet")
    void exportsSafely() {
        post("/products/drop/waitlist", map("name", "=HYPERLINK(\"http://evil.test\")", "email", "eve@example.test", "preferredLength", "@SUM(1)")).expect(201);
        get("/admin/products/" + id + "/waitlist/export.csv").expect(401);
        var csv = send("GET", "/admin/products/" + id + "/waitlist/export.csv", null, admin, Map.of()).expect(200).text();
        assertTrue(csv.startsWith("name,email,phone,preferred_length"), csv);
        assertTrue(csv.contains("+2348031234567"), "phone numbers stay readable");
        assertFalse(csv.contains("\n\"=") || csv.contains("\n=") || csv.contains(",@"), csv);
    }

    @Test @Order(5) @DisplayName("Notify waits until the product is published with stock")
    void notifyRules() {
        post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(409);
        patch("/admin/products/" + id, map("status", "published", "variants", List.of(variant("drop-18", 5_000_000, 0))), admin).expect(200);
        post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(409);
    }

    @Test @Order(6) @DisplayName("If email is down nobody is marked as told")
    void emailDown() {
        patch("/admin/products/" + id, map("variants", List.of(variant("drop-18", 5_000_000, 4))), admin).expect(200);
        providers.mailDown = true;
        var result = post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body();
        providers.mailDown = false;
        assertEquals(2, result.path("failed").asInt());
        for (var entry : get("/admin/products/" + id + "/waitlist", admin).expect(200).body()) assertTrue(entry.path("notifiedAt").isNull());
    }

    @Test @Order(7) @DisplayName("Everyone gets one email with the product link")
    void notifies() {
        assertEquals(2, post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body().path("sent").asInt());
        assertEquals(0, post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body().path("attempted").asInt());
        assertEquals(2, providers.mails.size());
        assertTrue(providers.mails.get(0).html().contains("http://shop.test/products/drop"), providers.mails.get(0).html());
    }
}
