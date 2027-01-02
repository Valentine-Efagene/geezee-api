package com.geezee.api.e2e.sales;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Sales", purpose = "The shop takes a percentage or an amount off chosen pieces, for every way of paying or only one. The shop window, the quote and the order always agree on the price.")
class SalesE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000;
    private String admin, first, second, a18, a20, b18, plan, sale, placed;

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Lagos")); }
    private static Map<String, Object> sale(String name, LocalDate from, LocalDate to, Object... rules) {
        return map("name", name, "startsOn", from.toString(), "endsOn", to.toString(), "rules", List.of(rules));
    }
    private static Map<String, Object> percent(String product, String variant, String plan, int bps) {
        return map("productId", product, "variantId", variant, "planId", plan, "percentBps", bps);
    }
    private static Map<String, Object> amount(String product, String variant, String plan, int kobo) {
        return map("productId", product, "variantId", variant, "planId", plan, "amountKobo", kobo);
    }
    private String variant(String sku) { return db.queryForObject("select id from product_variants where sku=?", String.class, sku); }
    private JsonNode quote(String variant) {
        return post("/checkout/quote", map("pickup", true, "lines", List.of(map("variantId", variant, "quantity", 1)))).expect(200).body();
    }
    /** Full price, then the installment plan's. */
    private List<Integer> prices(String variant) {
        var plans = quote(variant).path("plans");
        return List.of(plans.get(0).path("subtotalKobo").asInt(), plans.get(1).path("subtotalKobo").asInt());
    }
    private JsonNode option(String slug, String id) {
        for (var v : get("/products/" + slug).expect(200).body().path("variants")) if (id.equals(v.path("id").asString())) return v;
        throw new AssertionError(id);
    }
    private List<String> slugs(String query) { return get("/products?" + query).expect(200).body().findValuesAsString("slug"); }

    @Test @Order(1) @DisplayName("Discounts that make no sense are refused")
    void rules() {
        admin = adminToken();
        first = post("/admin/products", product("amber", "published", variant("a-18", PRICE, 5), variant("a-20", PRICE + 2_000_000, 5)), admin).expect(201).body().path("id").asString();
        second = post("/admin/products", product("blue", "published", variant("b-18", PRICE - 500_000, 5)), admin).expect(201).body().path("id").asString();
        a18 = variant("a-18"); a20 = variant("a-20"); b18 = variant("b-18");
        plan = post("/admin/payment-plans", map("name", "2 parts", "kind", "installment", "active", true, "allProducts", true, "graceDays", 7, "cancellationFeeBps", 0,
                "steps", List.of(map("percentBps", 5000, "daysAfter", 0), map("percentBps", 5000, "daysAfter", 30))), admin).expect(201).body().path("id").asString();
        var day = today();
        post("/admin/sales", sale("None", day, day, percent(first, null, null, 0)), admin).expect(400);
        post("/admin/sales", sale("All", day, day, percent(first, null, null, 10_000)), admin).expect(400);
        post("/admin/sales", sale("Too much", day, day, amount(first, null, null, PRICE)), admin).expect(400);
        post("/admin/sales", sale("Kobo", day, day, amount(first, null, null, 150_050)), admin).expect(400);
        post("/admin/sales", sale("Both", day, day, map("productId", first, "percentBps", 1000, "amountKobo", 100_000)), admin).expect(400);
        post("/admin/sales", sale("Neither", day, day, map("productId", first)), admin).expect(400);
        post("/admin/sales", sale("Twice", day, day, percent(first, null, null, 1000), amount(first, null, null, 100_000)), admin).expect(400);
        post("/admin/sales", sale("Mixed up", day, day, percent(first, b18, null, 1000)), admin).expect(400);
        post("/admin/sales", sale("No plan", day, day, percent(first, null, "gone", 1000)), admin).expect(400);
        post("/admin/sales", sale("Backwards", day, day.minusDays(1), percent(first, null, null, 1000)), admin).expect(400);
        post("/admin/sales", sale("Guest", day, day, percent(first, null, null, 1000))).expect(401);
        assertEquals(2, get("/admin/sales/products", admin).expect(200).body().size());
    }

    @Test @Order(2) @DisplayName("A draft changes nothing. Once on, paying in full is cheaper and installments are not")
    void onlyInFull() {
        sale = post("/admin/sales", sale("Detty December", today(), today().plusDays(3), percent(first, null, "full", 1000)), admin).expect(201).body().path("id").asString();
        assertEquals(List.of(PRICE, PRICE), prices(a18));
        assertEquals("live", post("/admin/sales/" + sale + "/activate", null, admin).expect(200).body().path("state").asString());
        assertEquals(List.of(9_000_000, PRICE), prices(a18));
        assertEquals(9_000_000, option("amber", a18).path("priceKobo").asInt());
        assertEquals(PRICE, option("amber", a18).path("wasPriceKobo").asInt());
        assertTrue(option("blue", b18).path("wasPriceKobo").isNull());
        assertEquals(5_000_000, quote(a18).path("plans").get(1).path("payments").get(0).path("amountKobo").asInt());
    }

    @Test @Order(3) @DisplayName("The shop's price filter and order go by the sale price")
    void browsing() {
        assertEquals(List.of("amber", "blue"), slugs("sort=price_asc"));
        assertEquals(List.of("blue", "amber"), slugs("sort=price_desc"));
        assertEquals(List.of("amber"), slugs("maxPriceKobo=9200000"));
        assertEquals(9_000_000, get("/catalog/filters").expect(200).body().path("minPriceKobo").asInt());
        for (var card : get("/products").expect(200).body())
            if ("amber".equals(card.path("slug").asString())) assertEquals(PRICE, card.path("wasPriceKobo").asInt());
    }

    @Test @Order(4) @DisplayName("An option beats its product, then a plan beats every plan")
    void mostSpecific() {
        put("/admin/sales/" + sale, sale("Detty December", today(), today().plusDays(3), percent(first, null, null, 1000), percent(first, null, plan, 500),
                amount(first, a20, null, 3_000_000), percent(second, null, null, 3333)), admin).expect(200);
        assertEquals(List.of(9_000_000, 9_500_000), prices(a18));
        assertEquals(List.of(9_000_000, 9_000_000), prices(a20));
        // 33.33% off ₦95,000, in whole naira.
        assertEquals(6_333_600, prices(b18).get(0));
    }

    @Test @Order(5) @DisplayName("An order is placed at the sale price for its plan, and a total from before is refused")
    void ordered() {
        assertEquals("PRICE_CHANGED", post("/checkout", with(order(a18, 1), "planId", "full", "expectedTotalKobo", PRICE + DELIVERY_FEE)).expect(409).body().path("code").asString());
        var full = post("/checkout", with(order(a18, 1), "planId", "full", "expectedTotalKobo", 9_000_000 + DELIVERY_FEE)).expect(201).body();
        placed = full.path("orderId").asString();
        assertEquals(9_000_000 + DELIVERY_FEE, full.path("totalKobo").asInt());
        assertEquals(9_500_000, post("/checkout", with(order(a18, 1), "planId", plan)).expect(201).body().path("subtotalKobo").asInt());
        var item = get("/admin/orders/" + placed, admin).expect(200).body().path("items").get(0);
        assertEquals(9_000_000, item.path("unitPriceKobo").asInt());
        assertEquals(PRICE, item.path("wasPriceKobo").asInt());
    }

    @Test @Order(6) @DisplayName("Two sales cannot run at once, and one planned for later waits for its day")
    void oneAtATime() {
        var clash = post("/admin/sales", sale("Clash", today().plusDays(3), today().plusDays(9), percent(first, null, null, 5000)), admin).expect(201).body().path("id").asString();
        assertTrue(post("/admin/sales/" + clash + "/activate", null, admin).expect(409).message().contains("Detty December"));
        put("/admin/sales/" + clash, sale("New year", today().plusDays(4), today().plusDays(9), percent(first, null, null, 5000)), admin).expect(200);
        assertEquals("scheduled", post("/admin/sales/" + clash + "/activate", null, admin).expect(200).body().path("state").asString());
        assertEquals(9_000_000, prices(a18).get(0));
        put("/admin/sales/" + sale, sale("Detty December", today(), today().plusDays(5), percent(first, null, null, 1000)), admin).expect(409);
        delete("/admin/sales/" + clash, admin).expect(400);
        var draft = post("/admin/sales", sale("Never", today(), today()), admin).expect(201).body().path("id").asString();
        post("/admin/sales/" + draft + "/activate", null, admin).expect(400);
        delete("/admin/sales/" + draft, admin).expect(204);
    }

    @Test @Order(7) @DisplayName("Lowering a price below its discount never makes a piece free")
    void loweredPrice() {
        patch("/admin/products/" + first + "/variants/" + a20, map("priceKobo", 2_000_000), admin).expect(200);
        assertEquals(2_000_000, prices(a20).get(0));
    }

    @Test @Order(8) @DisplayName("When the sale ends the price goes back, and an order already placed keeps its own")
    void ended() {
        assertEquals("ended", post("/admin/sales/" + sale + "/end", null, admin).expect(200).body().path("state").asString());
        assertEquals(List.of(PRICE, PRICE), prices(a18));
        assertTrue(option("amber", a18).path("wasPriceKobo").isNull());
        var key = db.queryForObject("select payment_access_token from orders where id=?", String.class, placed);
        post("/orders/" + placed + "/payment", map("paymentAccessToken", key)).expect(201);
        var reference = db.queryForObject("select paystack_reference from orders where id=?", String.class, placed);
        assertEquals(9_000_000 + DELIVERY_FEE, providers.initialized.get(reference).path("amount").asInt());
        put("/admin/sales/" + sale, sale("Again", today(), today(), percent(first, null, null, 1000)), admin).expect(400);
        post("/admin/sales/" + sale + "/activate", null, admin).expect(400);
    }

    @Test @Order(9) @DisplayName("A sold-out piece shows what it costs to pre-order, not the discount for paying in full")
    void preOrders() {
        post("/admin/payment-plans", map("name", "Pre-order", "kind", "preorder", "active", true, "allProducts", true, "graceDays", 7, "cancellationFeeBps", 0,
                "steps", List.of(map("percentBps", 10_000, "daysAfter", 0))), admin).expect(201);
        patch("/admin/products/" + second + "/variants/" + b18, map("stock", 0), admin).expect(200);
        var full = post("/admin/sales", sale("In full only", today(), today(), percent(second, null, "full", 1000)), admin).expect(201).body().path("id").asString();
        post("/admin/sales/" + full + "/activate", null, admin).expect(200);
        assertEquals(PRICE - 500_000, option("blue", b18).path("priceKobo").asInt());
        put("/admin/sales/" + full, sale("Everything", today(), today(), percent(second, null, null, 1000)), admin).expect(200);
        assertEquals(8_550_000, option("blue", b18).path("priceKobo").asInt());
    }
}
