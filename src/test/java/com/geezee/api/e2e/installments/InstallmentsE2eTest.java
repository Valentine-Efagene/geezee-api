package com.geezee.api.e2e.installments;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.e2e.support.FakeProviders.Transaction;
import com.geezee.api.orders.service.PaymentReminders;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

@ApiJourney(title = "Paying in installments", purpose = "The shop sets how a price is split. The wig is held from the first payment, delivered only after the last, and every naira is booked once.")
class InstallmentsE2eTest extends ApiE2eTest {
    private static final int PRICE = 10_000_000, TOTAL = PRICE + DELIVERY_FEE;
    @Autowired PaymentReminders reminders;
    private String admin, wig, other, product, plan, orderId, token;
    private long transaction = 100;

    private static Map<String, Object> step(int bps, int days) { return map("percentBps", bps, "daysAfter", days); }
    private static Map<String, Object> plan(String name, Object... steps) {
        return map("name", name, "kind", "installment", "active", true, "allProducts", true, "graceDays", 7, "cancellationFeeBps", 1000, "steps", List.of(steps));
    }
    private JsonNode order(String id) { return get("/admin/orders/" + id, admin).expect(200).body(); }
    private JsonNode view(String id, String key) { return post("/orders/view", map("reference", id, "paymentAccessToken", key)).expect(200).body(); }
    private String reference(String id) { return db.queryForObject("select paystack_reference from orders where id=?", String.class, id); }
    private JsonNode place(String variant, String planId, Object... more) {
        return post("/checkout", with(with(order(variant, 1), "planId", planId), more)).expect(201).body();
    }
    /** Opens the payment page and pays what it asks for. */
    private long pay(String id, String key, boolean all) {
        post("/orders/" + id + "/payment", map("paymentAccessToken", key, "payAll", all)).expect(201);
        var asked = providers.initialized.get(reference(id)).path("amount").asLong();
        webhook("charge.success", "success", reference(id), asked, ++transaction, id).expect(200);
        return asked;
    }
    private long balance(String code) {
        for (var a : get("/admin/finance/accounts", admin).expect(200).body()) if (code.equals(a.path("code").asString())) return a.path("balanceKobo").asLong();
        throw new AssertionError(code);
    }

    @Test @Order(1) @DisplayName("A plan is refused unless its payments add up to 100% and come one after another")
    void planRules() {
        admin = adminToken();
        assertTrue(post("/admin/payment-plans", plan("Short", step(4000, 0), step(3000, 30)), admin).expect(400).message().contains("70%"));
        post("/admin/payment-plans", plan("Long", step(4000, 0), step(7000, 30)), admin).expect(400);
        post("/admin/payment-plans", plan("Late start", step(4000, 5), step(6000, 30)), admin).expect(400);
        post("/admin/payment-plans", plan("Same day", step(4000, 0), step(3000, 30), step(3000, 30)), admin).expect(400);
        post("/admin/payment-plans", plan("One", step(10000, 0)), admin).expect(400);
        post("/admin/payment-plans", with(plan("Nothing", step(4000, 0), step(6000, 30)), "allProducts", false), admin).expect(400);
        post("/admin/payment-plans", plan("Guest", step(4000, 0), step(6000, 30))).expect(401);
        plan = post("/admin/payment-plans", plan("3 months", step(4000, 0), step(3000, 30), step(3000, 60)), admin).expect(201).body().path("id").asString();
        post("/admin/payment-plans", plan("3 MONTHS", step(4000, 0), step(6000, 30)), admin).expect(409);
        put("/admin/payment-plans/full", plan("Full", step(4000, 0), step(6000, 30)), admin).expect(400);
        delete("/admin/payment-plans/full", admin).expect(400);
    }

    @Test @Order(2) @DisplayName("The bag is quoted with every plan, its dates, and delivery on the last payment")
    void quote() {
        var made = post("/admin/products", product("wig", "published", variant("wig-18", PRICE, 5), variant("wig-20", PRICE, 5)), admin).expect(201).body();
        product = made.path("id").asString();
        wig = made.path("variants").get(0).path("id").asString();
        other = made.path("variants").get(1).path("id").asString();
        var quote = post("/checkout/quote", map("state", "Lagos", "lines", List.of(map("variantId", wig, "quantity", 1)))).expect(200).body();
        assertEquals(PRICE, quote.path("subtotalKobo").asInt());
        assertEquals(List.of("full", plan), quote.path("plans").findValuesAsString("id"));
        var payments = quote.path("plans").get(1).path("payments");
        assertEquals("4000000,3000000,3350000", payments.get(0).path("amountKobo").asString() + "," + payments.get(1).path("amountKobo").asString()
                + "," + payments.get(2).path("amountKobo").asString());
        assertEquals(today().plusDays(30).toString(), payments.get(1).path("dueOn").asString());
        assertEquals(PRICE, post("/checkout/quote", map("pickup", true, "lines", List.of(map("variantId", wig, "quantity", 1)))).expect(200)
                .body().path("plans").get(1).path("totalKobo").asInt());
    }

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Lagos")); }

    @Test @Order(3) @DisplayName("Checkout refuses a total the shopper was not shown, and a plan that is not offered")
    void checkoutRules() {
        assertEquals("PRICE_CHANGED", post("/checkout", with(order(wig, 1), "planId", plan, "expectedTotalKobo", TOTAL - 1)).expect(409).body().path("code").asString());
        assertEquals("PLAN_UNAVAILABLE", post("/checkout", with(order(wig, 1), "planId", "nope")).expect(409).body().path("code").asString());
        assertEquals(5, stock(wig));
    }

    @Test @Order(4) @DisplayName("Switching plan at checkout replaces the order instead of keeping the old amounts")
    void switchPlan() {
        var bag = order(wig, 1);
        var full = post("/checkout", with(bag, "expectedTotalKobo", TOTAL)).expect(201).body().path("orderId").asString();
        var parts = post("/checkout", with(bag, "planId", plan, "expectedTotalKobo", TOTAL)).expect(201).body();
        orderId = parts.path("orderId").asString();
        token = parts.path("paymentAccessToken").asString();
        assertNotEquals(full, orderId);
        assertEquals("cancelled", orderStatus(full));
        assertEquals(4, stock(wig));
        assertEquals(orderId, post("/checkout", with(bag, "planId", plan)).expect(201).body().path("orderId").asString());
    }

    @Test @Order(5) @DisplayName("The first payment holds the wig and starts the dates, and is not a sale yet")
    void downPayment() {
        assertEquals(4_000_000, pay(orderId, token, false));
        var o = view(orderId, token);
        assertEquals("part_paid", o.path("status").asString());
        assertEquals(4_000_000, o.path("plan").path("paidKobo").asInt());
        assertEquals(3_000_000, o.path("plan").path("nextAmountKobo").asInt());
        assertEquals(today().plusDays(30).toString(), o.path("plan").path("nextDueOn").asString());
        assertTrue(o.path("paidAt").isNull());
        assertEquals(4_000_000, balance("2100"));
        assertEquals(0, balance("4000"));
        assertTrue(providers.mails.stream().anyMatch(m -> m.to().equals("ada@example.test") && m.text().contains("₦40,000") && m.text().contains("Left to pay: ₦63,500")));
        assertTrue(providers.mails.stream().anyMatch(m -> m.to().equals(ADMIN) && m.text().contains("Do not send it yet")));
        assertTrue(providers.mails.stream().noneMatch(m -> m.text().contains("{{")), "every placeholder is filled");
    }

    @Test @Order(6) @DisplayName("A part-paid order cannot be delivered, has no receipt, and is listed as still being paid")
    void notDeliverable() {
        put("/admin/orders/" + orderId + "/delivery", map("status", "preparing"), admin).expect(409);
        post("/orders/" + orderId + "/receipt", map("paymentAccessToken", token)).expect(409);
        assertEquals(0, get("/admin/orders", admin).expect(200).body().size());
        var row = get("/admin/orders/part-paid", admin).expect(200).body().get(0);
        assertEquals(orderId, row.path("id").asString());
        assertEquals(TOTAL - 4_000_000, row.path("outstandingKobo").asInt());
        assertFalse(row.path("late").asBoolean());
        assertEquals(0, get("/admin/dashboard", admin).expect(200).body().path("toFulfil").asInt());
    }

    @Test @Order(7) @DisplayName("The same webhook twice books once")
    void repeated() {
        var reference = reference(orderId);
        db.update("delete from payment_webhook_inbox");
        webhook("charge.success", "success", reference, 4_000_000, transaction, orderId).expect(200);
        assertEquals(4_000_000, balance("2100"));
    }

    @Test @Order(8) @DisplayName("A declined second payment keeps the order and the wig")
    void declined() {
        post("/orders/" + orderId + "/payment", map("paymentAccessToken", token)).expect(201);
        webhook("charge.failed", "failed", reference(orderId), 3_000_000, ++transaction, orderId).expect(200);
        db.update("update orders set updated_at=now()-interval '5 days' where id=?", orderId);
        post("/checkout", with(order(other, 1))).expect(201);
        assertEquals("part_paid", orderStatus(orderId));
        assertEquals(4, stock(wig));
    }

    @Test @Order(9) @DisplayName("Changing the plan leaves orders already placed alone")
    void editPlan() {
        put("/admin/payment-plans/" + plan, with(plan("3 months", step(5000, 0), step(5000, 10)), "cancellationFeeBps", 5000), admin).expect(200);
        var p = view(orderId, token).path("plan");
        assertEquals(3, p.path("payments").size());
        assertEquals(1000, p.path("feeBps").asInt());
        put("/admin/payment-plans/" + plan, plan("3 months", step(4000, 0), step(3000, 30), step(3000, 60)), admin).expect(200);
    }

    @Test @Order(10) @DisplayName("Reminders go out once before, on and after the due date")
    void reminders() {
        for (var when : List.of("3|is due on", "0|is due today", "-1|is late")) {
            var parts = when.split("\\|");
            db.update("update order_installments set due_on=cast(? as date)+position-2 where order_id=? and position>1", java.sql.Date.valueOf(today().plusDays(Long.parseLong(parts[0]))), orderId);
            db.update("update order_installments set due_on=due_on+40 where order_id=? and position=3", orderId);
            providers.mails.clear();
            reminders.sendSome();
            reminders.sendSome();
            assertEquals(1, providers.mails.size(), when);
            assertTrue(providers.mails.get(0).subject().contains(parts[1]), providers.mails.get(0).subject());
        }
        assertTrue(get("/admin/orders/part-paid", admin).expect(200).body().get(0).path("late").asBoolean());
        assertFalse(get("/admin/orders/part-paid", admin).expect(200).body().get(0).path("lapsed").asBoolean());
        db.update("update order_installments set due_on=due_on-7 where order_id=? and position=2", orderId);
        assertTrue(get("/admin/orders/part-paid", admin).expect(200).body().get(0).path("lapsed").asBoolean());
        assertEquals(1, get("/admin/dashboard", admin).expect(200).body().path("lapsedPlans").asInt());
    }

    @Test @Order(11) @DisplayName("The last payment makes it a sale that can be delivered")
    void complete() {
        assertEquals(3_000_000, pay(orderId, token, false));
        assertEquals("part_paid", orderStatus(orderId));
        providers.mails.clear();
        assertEquals(3_350_000, pay(orderId, token, false));
        var o = view(orderId, token);
        assertEquals("paid", o.path("status").asString());
        assertEquals(0, o.path("plan").path("outstandingKobo").asInt());
        assertTrue(o.path("plan").path("nextAmountKobo").isNull());
        assertEquals(0, balance("2100"));
        assertEquals(PRICE, balance("4000"));
        assertEquals(DELIVERY_FEE, balance("4100"));
        assertEquals(TOTAL, balance("1100"));
        assertEquals(2, providers.mails.size(), "a confirmation and a new order email");
        post("/orders/" + orderId + "/payment", map("paymentAccessToken", token)).expect(409);
        put("/admin/orders/" + orderId + "/delivery", map("status", "preparing"), admin).expect(200);
        post("/orders/" + orderId + "/receipt", map("paymentAccessToken", token)).expect(200);
    }

    @Test @Order(12) @DisplayName("Everything left can be paid at once, even when Paystack only tells us as the shopper returns")
    void payOff() {
        var placed = place(wig, plan);
        String id = placed.path("orderId").asString(), key = placed.path("paymentAccessToken").asString();
        post("/orders/" + id + "/payment", map("paymentAccessToken", key)).expect(201);
        providers.transactions.put(reference(id), new Transaction("success", 4_000_000, 901, 60_000));
        assertEquals("part_paid", view(reference(id), key).path("status").asString());
        assertEquals(TOTAL - 4_000_000, pay(id, key, true));
        var o = view(id, key);
        assertEquals("paid", o.path("status").asString());
        for (var p : o.path("plan").path("payments")) assertFalse(p.path("paidAt").isNull());
    }

    @Test @Order(13) @DisplayName("A plan for chosen products is only offered for them, and a plan that is off is not offered")
    void chosenProducts() {
        var second = post("/admin/products", product("bob", "published", variant("bob-12", PRICE, 5)), admin).expect(201).body();
        String bob = second.path("variants").get(0).path("id").asString();
        put("/admin/payment-plans/" + plan, with(plan("3 months", step(4000, 0), step(6000, 30)), "allProducts", false, "productIds", List.of(product)), admin).expect(200);
        var mixed = map("lines", List.of(map("variantId", wig, "quantity", 1), map("variantId", bob, "quantity", 1)));
        assertEquals(1, post("/checkout/quote", mixed).expect(200).body().path("plans").size());
        assertEquals(2, post("/checkout/quote", map("lines", List.of(map("variantId", wig, "quantity", 1)))).expect(200).body().path("plans").size());
        put("/admin/payment-plans/" + plan, with(plan("3 months", step(4000, 0), step(6000, 30)), "active", false), admin).expect(200);
        assertEquals(1, post("/checkout/quote", map("lines", List.of(map("variantId", wig, "quantity", 1)))).expect(200).body().path("plans").size());
        delete("/admin/payment-plans/" + plan, admin).expect(204);
        assertEquals("3 months", view(orderId, token).path("plan").path("name").asString());
    }

    @Test @Order(14) @DisplayName("Every journal entry balances")
    void balanced() {
        assertEquals(0, db.queryForObject("select count(*) from (select 1 from journal_lines group by entry_id having sum(debit_kobo)<>sum(credit_kobo)) x", Integer.class));
    }
}
