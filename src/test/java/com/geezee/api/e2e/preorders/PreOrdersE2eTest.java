package com.geezee.api.e2e.preorders;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Paid pre-orders", purpose = "A first payment secures a slot for a wig the shop does not have. When stock comes in, whoever has waited longest gets it first, and it is sent once it is fully paid.")
class PreOrdersE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000;
    private String admin, product, wig, plan, installments;
    private Placed ada, ben, cy;
    private long transaction = 500;

    private record Placed(String id, String key, String email) {}

    private static Map<String, Object> plan(String name, String kind, Object... steps) {
        return map("name", name, "kind", kind, "active", true, "allProducts", true, "graceDays", 7, "cancellationFeeBps", 1000, "steps", List.of(steps));
    }
    private static Map<String, Object> step(int bps, int days) { return map("percentBps", bps, "daysAfter", days); }
    private static Map<String, Object> bag(String variant, String email) { return with(order(variant, 1), "customerEmail", email); }

    private Placed preOrder(String email) {
        var placed = post("/checkout", with(bag(wig, email), "planId", plan)).expect(201).body();
        return new Placed(placed.path("orderId").asString(), placed.path("paymentAccessToken").asString(), email);
    }
    private void pay(Placed p, boolean all) {
        post("/orders/" + p.id() + "/payment", map("paymentAccessToken", p.key(), "payAll", all)).expect(201);
        var reference = db.queryForObject("select paystack_reference from orders where id=?", String.class, p.id());
        webhook("charge.success", "success", reference, providers.initialized.get(reference).path("amount").asLong(), ++transaction, p.id()).expect(200);
    }
    private JsonNode view(Placed p) { return post("/orders/view", map("reference", p.id(), "paymentAccessToken", p.key())).expect(200).body(); }
    private boolean waiting(Placed p) { return view(p).path("plan").path("waitingForStock").asBoolean(); }
    private JsonNode toStock() { return get("/admin/to-stock", admin).expect(200).body(); }
    private JsonNode quote(String variant, boolean ahead) {
        return post("/checkout/quote", map("pickup", true, "preorder", ahead, "lines", List.of(map("variantId", variant, "quantity", 1)))).expect(200).body().path("plans");
    }
    private long arrivals(String email) {
        return providers.mails.stream().filter(m -> m.to().equals(email) && m.subject().contains("pre-order is here")).count();
    }

    @Test @Order(1) @DisplayName("A sold-out wig can only be pre-ordered once there is a plan for it, and never while it is in stock")
    void offered() {
        admin = adminToken();
        var made = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 0), variant("wig-20", PRICE, 3)), admin).expect(201).body();
        product = made.path("id").asString();
        wig = db.queryForObject("select id from product_variants where sku='wig-18'", String.class);
        String here = db.queryForObject("select id from product_variants where sku='wig-20'", String.class);
        installments = post("/admin/payment-plans", plan("3 months", "installment", step(4000, 0), step(6000, 30)), admin).expect(201).body().path("id").asString();
        assertFalse(get("/products/wig").expect(200).body().path("preorder").asBoolean());
        assertEquals(0, quote(wig, true).size());
        plan = post("/admin/payment-plans", plan("Pre-order", "preorder", step(5000, 0), step(5000, 30)), admin).expect(201).body().path("id").asString();
        assertTrue(get("/products/wig").expect(200).body().path("preorder").asBoolean());
        assertEquals(List.of(plan), quote(wig, true).findValuesAsString("id"));
        assertEquals(0, quote(here, true).size());
        assertEquals(List.of("full", installments), quote(here, false).findValuesAsString("id"));
        assertEquals("PLAN_UNAVAILABLE", post("/checkout", with(order(here, 1), "planId", plan)).expect(409).body().path("code").asString());
        post("/checkout", with(order(wig, 1), "planId", installments)).expect(409);
        post("/checkout", with(order(wig, 2), "planId", plan)).expect(400);
    }

    @Test @Order(2) @DisplayName("Placing a pre-order secures nothing until the first payment is in")
    void threshold() {
        ada = preOrder("ada@example.test");
        assertEquals(0, stock(wig));
        assertEquals(0, toStock().size());
        ben = preOrder("ben@example.test");
        // Ben pays first, so Ben is first in line.
        pay(ben, false);
        pay(ada, false);
        var row = toStock().get(0);
        assertEquals(2, row.path("slots").asInt());
        assertEquals(PRICE, row.path("paidKobo").asLong());
        assertEquals(2 * DELIVERY_FEE + PRICE, row.path("outstandingKobo").asLong());
        assertEquals(2, get("/admin/dashboard", admin).expect(200).body().path("toStock").asInt());
        assertTrue(waiting(ada));
        assertTrue(view(ada).path("deliveryEstimate").isNull());
    }

    @Test @Order(3) @DisplayName("A fully paid pre-order still waits for its wig before it can be sent")
    void paidButWaiting() {
        pay(ada, true);
        assertEquals("paid", orderStatus(ada.id()));
        assertTrue(waiting(ada));
        assertTrue(put("/admin/orders/" + ada.id() + "/delivery", map("status", "preparing"), admin).expect(409).message().contains("waiting for stock"));
        assertEquals(0, get("/admin/dashboard", admin).expect(200).body().path("toFulfil").asInt());
        assertEquals(0, get("/admin/deliveries", admin).expect(200).body().size());
        assertEquals(1, toStock().get(0).path("fullyPaid").asInt());
    }

    @Test @Order(4) @DisplayName("One wig arrives: it goes to whoever paid first, and nobody else can buy it")
    void firstInLine() {
        providers.mails.clear();
        var arrived = post("/admin/to-stock/" + wig + "/arrived", map("quantity", 1), admin).expect(200).body();
        assertEquals(1, arrived.path("toPreOrders").asInt());
        assertEquals(0, arrived.path("onSale").asInt());
        assertEquals(0, stock(wig));
        assertFalse(waiting(ben));
        assertTrue(waiting(ada));
        assertEquals(1, arrivals("ben@example.test"));
        assertEquals(0, arrivals("ada@example.test"));
        assertTrue(providers.mails.stream().anyMatch(m -> m.text().contains("Pay the ₦53,500 that is left")), providers.mails.toString());
        post("/checkout", order(wig, 1)).expect(409);
        // Here, but not fully paid.
        put("/admin/orders/" + ben.id() + "/delivery", map("status", "preparing"), admin).expect(409);
    }

    @Test @Order(5) @DisplayName("Cancelling hands the wig to the next in line instead of putting it on sale")
    void passedOn() {
        post("/orders/" + ben.id() + "/cancel", map("paymentAccessToken", ben.key())).expect(200);
        post("/admin/orders/" + ben.id() + "/cancellation", map("approve", true), admin).expect(200);
        assertEquals("cancelled", orderStatus(ben.id()));
        assertFalse(waiting(ada));
        assertEquals(0, stock(wig));
        assertEquals(0, toStock().size());
        assertFalse(view(ada).path("deliveryEstimate").path("from").isNull());
        assertEquals(1, get("/admin/deliveries", admin).expect(200).body().size());
        put("/admin/orders/" + ada.id() + "/delivery", map("status", "preparing"), admin).expect(200);
    }

    @Test @Order(6) @DisplayName("Cancelling a slot that is still waiting puts nothing back in stock")
    void cancelWaiting() {
        cy = preOrder("cy@example.test");
        pay(cy, false);
        post("/admin/orders/" + cy.id() + "/cancel", map("reason", "Supplier stopped making it"), admin).expect(200);
        assertEquals("cancelled", orderStatus(cy.id()));
        assertEquals(0, stock(wig));
        assertEquals(0, toStock().size());
        assertEquals(5_000_000, db.queryForObject("select sum(net_refund_kobo) from order_refunds where order_id=?", Integer.class, cy.id()), "no fee when the shop cancels");
    }

    @Test @Order(7) @DisplayName("Someone who asked to cancel is passed over, and takes what is left when the shop says no")
    void declined() {
        var dee = preOrder("dee@example.test");
        pay(dee, false);
        post("/orders/" + dee.id() + "/cancel", map("paymentAccessToken", dee.key())).expect(200);
        patch("/admin/products/" + product + "/variants/" + wig, map("stock", 1), admin).expect(200);
        assertEquals(1, stock(wig));
        post("/admin/orders/" + dee.id() + "/cancellation", map("approve", false), admin).expect(200);
        assertEquals(0, stock(wig));
        assertFalse(waiting(dee));
    }

    @Test @Order(8) @DisplayName("Adding stock on the product page serves pre-orders first, and the rest goes on sale")
    void stockEdit() {
        var eve = preOrder("eve@example.test");
        pay(eve, false);
        providers.mails.clear();
        var saved = patch("/admin/products/" + product + "/variants/" + wig, map("stock", 4), admin).expect(200).body();
        assertEquals(3, stock(wig));
        assertTrue(saved.path("variants").findValuesAsString("stock").contains("3"));
        assertEquals(1, arrivals("eve@example.test"));
        assertFalse(waiting(eve));
    }

    @Test @Order(9) @DisplayName("A late first payment takes a wig that has come in since, and an unpaid pre-order that is dropped adds none")
    void lateFirstPayment() {
        patch("/admin/products/" + product + "/variants/" + wig, map("stock", 0), admin).expect(200);
        var fay = preOrder("fay@example.test");
        var gil = preOrder("gil@example.test");
        patch("/admin/products/" + product + "/variants/" + wig, map("stock", 2), admin).expect(200);
        post("/orders/" + gil.id() + "/cancel", map("paymentAccessToken", gil.key())).expect(200);
        assertEquals(2, stock(wig));
        pay(fay, false);
        assertEquals(1, stock(wig));
        assertFalse(waiting(fay));
        // Paying on the link after cancelling secures a slot too.
        pay(fay, true);
        assertEquals("paid", orderStatus(fay.id()));
        assertEquals(1, stock(wig));
    }

    @Test @Order(10) @DisplayName("A pre-order can be paid all at once, and a coming-soon wig shows its price and takes pre-orders")
    void comingSoon() {
        post("/admin/payment-plans", plan("Pre-order in full", "preorder", step(10000, 0)), admin).expect(201);
        post("/admin/products", product("soon", "coming_soon", variant("soon-18", PRICE, 0)), admin).expect(201);
        var soon = get("/products/soon").expect(200).body();
        assertEquals(PRICE, soon.path("variants").get(0).path("priceKobo").asInt());
        var card = get("/products?availability=coming_soon").expect(200).body().get(0);
        assertEquals(PRICE, card.path("priceKobo").asInt());
        assertTrue(card.path("preorder").asBoolean());
        assertEquals(2, quote(soon.path("variants").get(0).path("id").asString(), true).size());
        delete("/admin/payment-plans/" + plan, admin).expect(204);
        plan = quote(soon.path("variants").get(0).path("id").asString(), true).get(0).path("id").asString();
        wig = soon.path("variants").get(0).path("id").asString();
        var hal = preOrder("hal@example.test");
        pay(hal, false);
        assertEquals("paid", orderStatus(hal.id()));
        assertTrue(waiting(hal));
        assertTrue(toStock().get(0).path("comingSoon").asBoolean());
        assertTrue(providers.mails.stream().anyMatch(m -> m.to().equals("hal@example.test") && m.text().contains("when your piece arrives")));
    }

    @Test @Order(11) @DisplayName("Every journal entry balances, and stock is never below zero")
    void balanced() {
        assertEquals(0, db.queryForObject("select count(*) from (select 1 from journal_lines group by entry_id having sum(debit_kobo)<>sum(credit_kobo)) x", Integer.class));
        assertEquals(0, db.queryForObject("select count(*) from product_variants where stock<0", Integer.class));
        get("/admin/to-stock").expect(401);
    }
}
