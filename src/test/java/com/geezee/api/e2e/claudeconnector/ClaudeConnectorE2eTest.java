package com.geezee.api.e2e.claudeconnector;

import static org.junit.jupiter.api.Assertions.*;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.geezee.api.claude.service.OAuthRules;
import com.geezee.api.claude.tools.ToolBox;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.transaction.PlatformTransactionManager;

@ApiJourney(title = "Looking things up from Claude", purpose = "The owner connects Claude, which can then read the whole shop and change nothing. The owner decides whether it sees contact details, and can end it at any time.")
class ClaudeConnectorE2eTest extends ApiE2eTest {
    private static final String BASE = "http://localhost:30001", OAUTH = "/connectors/claude/oauth", CALLBACK = "http://localhost:4567/callback";
    private static final int PRICE = 10_000_000;
    @LocalServerPort int http;
    @Autowired ToolBox tools;
    @Autowired PlatformTransactionManager transactions;
    private final ObjectMapper json = new ObjectMapper();
    private final String verifier = OAuthRules.secret();
    private String admin, access, refresh, lastCode, paid, partPaid, plan, productId;
    private long transaction = 900;

    // --- As Claude ----------------------------------------------------------------------------------------------

    private static String form(Map<String, String> values) {
        return values.entrySet().stream().map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }
    private static Map<String, String> strings(Object... pairs) {
        var m = new LinkedHashMap<String, String>();
        map(pairs).forEach((k, v) -> m.put(k, (String) v));
        return m;
    }
    private HttpResponse<String> authorize(Object... changes) {
        var query = strings("response_type", "code", "client_id", "claude", "redirect_uri", CALLBACK, "code_challenge", OAuthRules.hash(verifier), "code_challenge_method", "S256",
                "state", "st&te", "resource", BASE + "/mcp");
        query.putAll(strings(changes));
        return raw(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + http + OAUTH + "/authorize?" + form(query))).GET());
    }
    private HttpResponse<String> raw(HttpRequest.Builder request) {
        try { return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString()); } catch (Exception ex) { throw new AssertionError(ex); }
    }
    private Response token(Object... pairs) {
        var sent = raw(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + http + OAUTH + "/token")).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(strings(pairs)))));
        try { return new Response(sent.statusCode(), json.readTree(sent.body()), sent.body()); } catch (Exception ex) { throw new AssertionError(sent.body(), ex); }
    }
    private Response redeem(String code, String proof) {
        return token("grant_type", "authorization_code", "client_id", "claude", "code", code, "redirect_uri", CALLBACK, "code_verifier", proof, "resource", BASE + "/mcp");
    }
    private String request() { return authorize().headers().firstValue("Location").orElseThrow().replaceFirst(".*request=", ""); }
    private String approve() {
        var url = post("/admin/claude/requests/" + request() + "/decision", map("approve", true), admin).expect(200).body().path("redirectUrl").asString();
        assertTrue(url.startsWith(CALLBACK + "?") && url.contains("state=st%26te"), url);
        return url.replaceFirst(".*code=([^&]+).*", "$1");
    }
    private void connect() {
        lastCode = approve();
        var tokens = redeem(lastCode, verifier).expect(200).body();
        access = tokens.path("access_token").asString(); refresh = tokens.path("refresh_token").asString();
    }
    private Response mcp(String method, Object params) { return post("/mcp", map("jsonrpc", "2.0", "id", 1, "method", method, "params", params), access); }
    private JsonNode call(String tool, Object... arguments) { return mcp("tools/call", map("name", tool, "arguments", map(arguments))).expect(200).body().path("result"); }
    private JsonNode read(String tool, Object... arguments) {
        var result = call(tool, arguments);
        assertFalse(result.path("isError").asBoolean(), () -> tool + ": " + result);
        try { return json.readTree(result.path("content").get(0).path("text").asString()); } catch (Exception ex) { throw new AssertionError(ex); }
    }
    private String refused(String tool, Object... arguments) {
        var result = call(tool, arguments);
        assertTrue(result.path("isError").asBoolean(), () -> tool + " should have been refused: " + result);
        return result.path("content").get(0).path("text").asString();
    }
    private void settings(boolean on, boolean contacts) { put("/admin/claude", map("enabled", on, "shareContacts", contacts), admin).expect(200); }
    private void pay(String id, String key) {
        post("/orders/" + id + "/payment", map("paymentAccessToken", key, "payAll", false)).expect(201);
        var reference = db.queryForObject("select paystack_reference from orders where id=?", String.class, id);
        webhook("charge.success", "success", reference, providers.initialized.get(reference).path("amount").asLong(), ++transaction, id).expect(200);
    }

    // --- Steps --------------------------------------------------------------------------------------------------

    @Test @Order(1) @DisplayName("It is off until the owner turns it on, and only the owner can")
    void off() {
        admin = adminToken();
        db.update("update claude_connector set enabled=false,share_contacts=false");
        get("/.well-known/oauth-protected-resource/mcp").expect(404);
        get("/.well-known/oauth-authorization-server").expect(404);
        post("/mcp", map("jsonrpc", "2.0", "id", 1, "method", "ping")).expect(404);
        assertEquals(404, authorize().statusCode());
        get("/admin/claude").expect(401);
        var shopper = signUp("bola@example.test").path("accessToken").asString();
        put("/admin/claude", map("enabled", true, "shareContacts", true), shopper).expect(403);
        settings(true, false);
        var view = get("/admin/claude", admin).expect(200).body();
        assertEquals(BASE + "/mcp", view.path("connectorUrl").asString());
        assertEquals(0, view.path("connections").size());
    }

    @Test @Order(2) @DisplayName("Claude finds where to sign in, and nothing else can register")
    void discovery() {
        var unauthorized = raw(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + http + "/mcp")).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}")));
        assertEquals(401, unauthorized.statusCode());
        assertTrue(unauthorized.headers().firstValue("WWW-Authenticate").orElse("").contains(BASE + "/.well-known/oauth-protected-resource/mcp"));
        assertEquals(BASE + "/mcp", get("/.well-known/oauth-protected-resource/mcp").expect(200).body().path("resource").asString());
        assertEquals(BASE + OAUTH + "/token", get("/.well-known/oauth-authorization-server").expect(200).body().path("token_endpoint").asString());
        assertEquals("claude", post(OAUTH + "/register", map("redirect_uris", List.of(CALLBACK))).expect(201).body().path("client_id").asString());
        post(OAUTH + "/register", map("redirect_uris", List.of(CALLBACK, "https://evil.test/callback"))).expect(400);
        post(OAUTH + "/register", map("client_name", "x")).expect(400);
        assertEquals(400, authorize("redirect_uri", "https://evil.test/callback").statusCode());
        assertEquals(401, authorize("client_id", "other").statusCode());
        assertTrue(authorize("code_challenge_method", "plain").headers().firstValue("Location").orElse("").contains("error=invalid_request"));
        assertTrue(authorize("resource", "https://evil.test/mcp").headers().firstValue("Location").orElse("").contains("error=invalid_target"));
    }

    @Test @Order(3) @DisplayName("Only the owner can approve, once, and the code works once for whoever asked")
    void signIn() {
        var id = request();
        get("/admin/claude/requests/" + id).expect(401);
        var shopper = post("/auth/token", map("email", "bola@example.test", "password", PASSWORD)).expect(200).body().path("accessToken").asString();
        post("/admin/claude/requests/" + id + "/decision", map("approve", true), shopper).expect(403);
        assertEquals("Claude Code on this computer", get("/admin/claude/requests/" + id, admin).expect(200).body().path("clientName").asString());
        assertTrue(post("/admin/claude/requests/" + id + "/decision", map("approve", false), admin).expect(200).body().path("redirectUrl").asString().contains("error=access_denied"));
        post("/admin/claude/requests/" + id + "/decision", map("approve", true), admin).expect(404);

        redeem(approve(), OAuthRules.secret()).expect(400);
        var late = approve();
        db.update("update claude_requests set code_expires_at=now()-interval '1 second' where code_hash=?", OAuthRules.hash(late));
        redeem(late, verifier).expect(400);

        connect();
        mcp("ping", Map.of()).expect(200);
        redeem(lastCode, verifier).expect(400);
        mcp("ping", Map.of()).expect(401);
        connect();
        assertEquals(0, db.queryForObject("select count(*) from claude_connections where access_token_hash=? or refresh_token_hash=?", Integer.class, access, refresh));
    }

    @Test @Order(4) @DisplayName("Claude's token opens nothing else, and the dashboard's token does not open Claude's address")
    void separateTokens() {
        for (var path : List.of("/admin/orders", "/admin/dashboard", "/me", "/orders/mine", "/admin/claude")) get(path, access).expect(401);
        post("/mcp", map("jsonrpc", "2.0", "id", 1, "method", "tools/list"), admin).expect(401);
        get("/mcp", access).expect(405);
    }

    @Test @Order(5) @DisplayName("Claude is told what it can do, and every tool is marked read-only")
    void handshake() {
        var hello = mcp("initialize", map("protocolVersion", "2025-06-18", "capabilities", Map.of(), "clientInfo", map("name", "t", "version", "1"))).expect(200).body().path("result");
        assertEquals("2025-06-18", hello.path("protocolVersion").asString());
        assertTrue(hello.path("instructions").asString().contains("Read-only"));
        post("/mcp", map("jsonrpc", "2.0", "method", "notifications/initialized"), access).expect(202);
        var list = mcp("tools/list", Map.of()).expect(200).body().path("result").path("tools");
        assertEquals(tools.list().size(), list.size());
        for (var t : list) assertTrue(t.path("annotations").path("readOnlyHint").asBoolean() && !t.path("description").asString().isBlank(), t.toString());
        assertEquals(-32601, mcp("server/discover", Map.of()).expect(200).body().path("error").path("code").asInt());
        assertEquals(-32602, mcp("tools/call", map("name", "delete_order")).expect(200).body().path("error").path("code").asInt());
        post("/mcp", "[]", access).expect(400);
    }

    @Test @Order(6) @DisplayName("Every tool answers in an empty shop")
    void emptyShop() {
        for (var t : tools.list()) if (((List<?>) ((Map<?, ?>) t.get("inputSchema")).get("required")).isEmpty()) read((String) t.get("name"));
    }

    @Test @Order(7) @DisplayName("Orders, money and customers match what was bought and paid")
    void figures() {
        var made = post("/admin/products", product("amber", "published", variant("a-18", PRICE, 5), variant("a-20", PRICE, 1)), admin).expect(201).body();
        productId = made.path("id").asString();
        var first = made.path("variants").get(0).path("id").asString();
        plan = post("/admin/payment-plans", map("name", "3 parts", "kind", "installment", "active", true, "allProducts", true, "graceDays", 7, "cancellationFeeBps", 1000,
                "steps", List.of(map("percentBps", 4000, "daysAfter", 0), map("percentBps", 3000, "daysAfter", 30), map("percentBps", 3000, "daysAfter", 60))), admin).expect(201).body().path("id").asString();
        var full = post("/checkout", order(first, 1)).expect(201).body();
        paid = full.path("orderId").asString(); pay(paid, full.path("paymentAccessToken").asString());
        var parts = post("/checkout", with(order(first, 1), "planId", plan, "customerName", "Chidi Eze", "customerEmail", "chidi@example.test", "customerPhone", "08055550000")).expect(201).body();
        partPaid = parts.path("orderId").asString(); pay(partPaid, parts.path("paymentAccessToken").asString());
        db.update("update order_installments set due_on=due_on-40 where order_id=?", partPaid);

        var orders = read("search_orders");
        assertEquals(2, orders.path("total").asInt());
        assertEquals(103_500 * 2, orders.path("totals").path("orderedNaira").asInt());
        assertEquals(143_500, orders.path("totals").path("paidNaira").asInt());
        assertEquals(List.of(partPaid), read("search_orders", "late", true).path("items").findValuesAsString("id"));
        assertEquals(List.of(paid), read("search_orders", "search", "#" + paid.substring(0, 8).toUpperCase(), "status", "paid").path("items").findValuesAsString("id"));
        assertEquals(0, read("search_orders", "search", "%").path("total").asInt());
        assertEquals(1, read("search_orders", "limit", 1, "page", 2).path("items").size());

        var one = read("get_order", "order", partPaid.substring(0, 8).toUpperCase());
        assertEquals("part_paid", one.path("status").asString());
        assertEquals(40_000, one.path("paidNaira").asInt());
        assertEquals(10, one.path("cancellationFeePercent").asInt());
        assertEquals("true,false", one.path("installments").get(1).path("late").asString() + "," + one.path("installments").get(2).path("late").asString());

        var owed = read("list_installments", "due", "late");
        assertEquals(30_000, owed.path("totals").path("owedNaira").asInt());
        assertEquals(10, owed.path("items").get(0).path("daysLate").asInt());
        assertEquals(1, read("list_installments", "due", "past_grace").path("total").asInt());
        assertEquals(List.of(paid), read("list_deliveries").path("items").findValuesAsString("id"));

        var dashboard = get("/admin/finance/summary", admin).expect(200).body();
        var books = read("get_finance_summary").path("totals");
        assertEquals(dashboard.path("netTotalKobo").asLong(), books.path("netTotalNaira").asLong() * 100);
        assertEquals(dashboard.path("depositsHeldKobo").asLong(), books.path("depositsHeldNaira").asLong() * 100);
        for (var by : List.of("day", "week", "month")) {
            long income = 0;
            for (var p : read("get_finance_summary", "groupBy", by).path("periods")) income += p.path("incomeNaira").asLong();
            assertEquals(103_500, income, by);
        }
        for (var by : List.of("day", "week", "month", "state", "payment_plan")) assertEquals(103_500, read("get_sales_report", "groupBy", by).path("rows").get(0).path("totalNaira").asInt(), by);
        for (var by : List.of("product", "option", "collection", "on_sale")) assertEquals(100_000, read("get_sales_report", "groupBy", by).path("rows").get(0).path("productsNaira").asInt(), by);
        assertEquals(143_500, read("list_payments").path("totals").path("amountNaira").asInt());
        var check = read("get_reconciliation");
        assertTrue(check.path("balanced").asBoolean());
        assertEquals(0, check.path("paidOrdersNotInLedger").size());
        assertEquals(check.path("depositsHeldNaira"), check.path("paidOnPartPaidOrdersNaira"));
        assertEquals(1, read("list_ledger_entries", "order", partPaid, "kind", "order_payment").path("total").asInt());

        assertEquals(1, read("list_stock", "maxStock", 1).path("total").asInt());
        assertEquals(1, read("search_products", "stock", "low", "collection", "Classic", "sort", "best_selling").path("items").get(0).path("piecesSold").asInt());
        assertEquals("3 parts", read("get_product", "product", "amber").path("paymentPlans").get(1).path("name").asString());
        for (var p : read("list_payment_plans")) if (plan.equals(p.path("id").asString())) assertEquals(40, p.path("payments").get(0).path("percent").asInt());

        var people = read("search_customers", "sort", "most_paid");
        assertEquals(3, people.path("total").asInt());
        assertEquals(103_500, people.path("items").get(0).path("paidNaira").asInt());
        assertEquals("Chidi Eze", read("get_customer", "customer", partPaid).path("name").asString());
        assertEquals(1, read("get_customer_report").path("totals").path("customers").asInt());
        assertEquals(2, read("get_overview").path("recentOrders").size());
        assertEquals("test", read("get_system_status").path("paystackMode").asString());
    }

    @Test @Order(8) @DisplayName("Contact details stay hidden until the owner shares them, and secrets always do")
    void contacts() {
        // Every tool, over the order that has the most to hide.
        post("/orders/" + paid + "/payment", map("paymentAccessToken", "wrong", "payAll", false));
        db.update("insert into order_deliveries(order_id,status,rider_name,rider_phone,delivery_code,rider_handoff_token_hash) values (?,'shipped','Musa','08099990000','4821','secret-hash')", paid);
        var hidden = everything();
        for (var secret : List.of("chidi@example.test", "ada@example.test", "08055550000", "+2348055550000", "12 Admiralty Way", "08099990000"))
            assertFalse(hidden.contains(secret), secret + " was shown");
        assertEquals(0, read("search_orders", "search", "chidi@example.test").path("total").asInt());

        settings(true, true);
        var shown = everything();
        for (var detail : List.of("chidi@example.test", "12 Admiralty Way", "08099990000")) assertTrue(shown.contains(detail), detail + " was not shown");
        assertEquals(1, read("search_orders", "search", "chidi@example.test").path("total").asInt());
        var token = db.queryForObject("select payment_access_token from orders where id=?", String.class, paid);
        for (var secret : List.of(token, "secret-hash", "4821\"", "password_hash", "scrypt", "sk_test", "totp")) assertFalse(shown.contains(secret), secret + " was shown");
        settings(true, false);
    }
    private String everything() {
        var all = new StringBuilder();
        for (var t : tools.list()) if (((List<?>) ((Map<?, ?>) t.get("inputSchema")).get("required")).isEmpty()) all.append(read((String) t.get("name")));
        clearRateLimits();
        return all.append(read("get_order", "order", paid)).append(read("get_customer", "customer", paid)).append(read("get_product", "product", productId)).toString();
    }

    @Test @Order(9) @DisplayName("Anything a tool does not understand is refused with the reason")
    void badArguments() {
        assertTrue(refused("search_orders", "status", "lost").contains("must be one of"));
        assertTrue(refused("search_orders", "from", "31/12/2026").contains("must be a day"));
        assertTrue(refused("search_orders", "from", "2026-12-31", "to", "2026-12-01").contains("before"));
        assertTrue(refused("search_orders", "limit", 51).contains("1 to 50"));
        assertTrue(refused("search_orders", "sql", "drop table orders").contains("no sql"));
        assertTrue(refused("get_order").contains("needed"));
        assertTrue(refused("get_order", "order", "' or 1=1 --").contains("no order"));
        assertTrue(refused("get_sales_report", "from", "2000-01-01").contains("three years"));
    }

    @Test @Order(10) @DisplayName("The database itself refuses to change anything during a lookup")
    void readOnly() {
        var before = db.queryForObject("select count(*) from orders", Integer.class);
        var lookup = new org.springframework.transaction.support.TransactionTemplate(transactions);
        lookup.setReadOnly(true);
        for (var sql : List.of("delete from orders", "update product_variants set stock=0", "create table x(id int)")) {
            var refused = assertThrows(org.springframework.dao.DataAccessException.class, () -> lookup.execute(s -> db.update(sql)));
            assertTrue(refused.getMessage().contains("read-only"), refused.getMessage());
        }
        assertEquals(before, db.queryForObject("select count(*) from orders", Integer.class));
    }

    @Test @Order(11) @DisplayName("Tokens are renewed, and an old one used again ends the connection")
    void renewing() {
        var old = refresh;
        var renewed = token("grant_type", "refresh_token", "client_id", "claude", "refresh_token", refresh).expect(200).body();
        mcp("ping", Map.of()).expect(401);
        access = renewed.path("access_token").asString(); refresh = renewed.path("refresh_token").asString();
        mcp("ping", Map.of()).expect(200);
        db.update("update claude_connections set refreshed_at=now()-interval '2 minutes' where revoked_at is null");
        token("grant_type", "refresh_token", "client_id", "claude", "refresh_token", old).expect(400);
        mcp("ping", Map.of()).expect(401);
        token("grant_type", "refresh_token", "client_id", "claude", "refresh_token", refresh).expect(400);
    }

    @Test @Order(12) @DisplayName("Disconnecting, turning it off or signing out everywhere ends access at once")
    void ending() {
        connect();
        var connections = get("/admin/claude", admin).expect(200).body().path("connections");
        assertEquals(1, connections.size());
        delete("/admin/claude/connections/" + connections.get(0).path("id").asString(), admin).expect(204);
        mcp("ping", Map.of()).expect(401);

        connect();
        settings(false, false);
        mcp("ping", Map.of()).expect(404);
        settings(true, false);
        mcp("ping", Map.of()).expect(200);
        post("/me/sign-out-everywhere", null, admin);
        mcp("ping", Map.of()).expect(401);
        assertEquals(LocalDate.now(ZoneId.of("Africa/Lagos")).plusDays(30), db.queryForObject("select max(expires_at at time zone 'Africa/Lagos')::date from claude_connections", LocalDate.class));
    }
}
