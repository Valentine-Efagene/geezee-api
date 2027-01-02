package com.geezee.api.e2e.waitlist;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "People still on the old waitlist", purpose = "Pre-orders replaced the free lists. Nobody new can join, but everyone already on one still gets the email they were promised, once.")
class WaitlistE2eTest extends ApiE2eTest {
    private String admin, id, gone;

    /** As the shop's old form saved it. {@code sku} is the sold-out option they asked about, or null for the whole product. */
    private void waiting(String name, String email, String phone, String length, String sku) {
        db.update("""
                insert into product_waitlist(id,product_id,name,email,phone,preferred_length,variant_id)
                values (?,?,?,?,?,?,(select id from product_variants where sku=?))
                """, java.util.UUID.randomUUID().toString(), id, name, email, phone, length, sku);
    }

    @Test @Order(1) @DisplayName("Nobody new can join, and the list from before is still there")
    void closed() {
        admin = adminToken();
        id = post("/admin/products", product("drop", "coming_soon"), admin).expect(201).body().path("id").asString();
        waiting("Ada", "ada@example.test", "+2348031234567", "18\"", null);
        assertTrue(post("/products/drop/waitlist", map("name", "Ben", "email", "ben@example.test")).status() >= 400);
        assertEquals(1, get("/admin/products/" + id + "/waitlist", admin).expect(200).body().size());
    }

    @Test @Order(2) @DisplayName("CSV export cannot run formulas in a spreadsheet")
    void exportsSafely() {
        waiting("=HYPERLINK(\"http://evil.test\")", "eve@example.test", null, "@SUM(1)", null);
        get("/admin/products/" + id + "/waitlist/export.csv").expect(401);
        var csv = send("GET", "/admin/products/" + id + "/waitlist/export.csv", null, admin, Map.of()).expect(200).text();
        assertTrue(csv.startsWith("name,email,phone,preferred_length"), csv);
        assertTrue(csv.contains("+2348031234567"), "phone numbers stay readable");
        assertFalse(csv.contains("\n\"=") || csv.contains("\n=") || csv.contains(",@"), csv);
    }

    @Test @Order(3) @DisplayName("Notify waits until the product is published with stock")
    void notifyRules() {
        post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(409);
        patch("/admin/products/" + id, map("status", "published", "variants", List.of(variant("drop-18", 5_000_000, 0))), admin).expect(200);
        post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(409);
    }

    @Test @Order(4) @DisplayName("If email is down nobody is marked as told")
    void emailDown() {
        patch("/admin/products/" + id, map("variants", List.of(variant("drop-18", 5_000_000, 4))), admin).expect(200);
        providers.mailDown = true;
        var result = post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body();
        providers.mailDown = false;
        assertEquals(2, result.path("failed").asInt());
        for (var entry : get("/admin/products/" + id + "/waitlist", admin).expect(200).body()) assertTrue(entry.path("notifiedAt").isNull());
    }

    @Test @Order(5) @DisplayName("Everyone gets one email with the product link")
    void notifies() {
        assertEquals(2, post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body().path("sent").asInt());
        assertEquals(0, post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body().path("attempted").asInt());
        assertEquals(2, providers.mails.size());
        assertTrue(providers.mails.get(0).html().contains("http://shop.test/products/drop"), providers.mails.get(0).html());
    }

    @Test @Order(6) @DisplayName("If email is down when a sold-out option returns, the save still works and the next one tries again")
    void alertsRetry() {
        patch("/admin/products/" + id, map("variants", List.of(variant("drop-18", 5_000_000, 0), variant("drop-20", 6_000_000, 2))), admin).expect(200);
        gone = db.queryForObject("select id from product_variants where sku='drop-18'", String.class);
        waiting(null, "cy@example.test", null, null, "drop-18");
        waiting("Ada", "ada@example.test", null, null, "drop-18");
        providers.mails.clear();
        providers.mailDown = true;
        patch("/admin/products/" + id, map("variants", List.of(variant("drop-18", 5_000_000, 3), variant("drop-20", 6_000_000, 2))), admin).expect(200);
        providers.mailDown = false;
        assertEquals(0, providers.mails.size());
        assertEquals(2, post("/admin/products/" + id + "/waitlist/notify", null, admin).expect(201).body().path("sent").asInt());
        var mail = providers.mails.stream().filter(m -> m.to().equals("cy@example.test")).findFirst().orElseThrow();
        assertTrue(mail.subject().contains("back in stock"), mail.subject());
        assertTrue(mail.html().contains("http://shop.test/products/drop?option=" + gone), mail.html());
        assertEquals(2, get("/admin/products/" + id + "/waitlist", admin).expect(200).body().findValuesAsString("variantLabel").stream().filter("DROP-18"::equals).count());
    }

    @Test @Order(7) @DisplayName("Everyone is told once")
    void alertsOnce() {
        providers.mails.clear();
        patch("/admin/products/" + id + "/variants/" + gone, map("stock", 0), admin).expect(200);
        patch("/admin/products/" + id + "/variants/" + gone, map("stock", 2), admin).expect(200);
        assertEquals(0, providers.mails.size());
    }
}
