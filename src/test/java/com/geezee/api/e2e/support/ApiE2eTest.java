package com.geezee.api.e2e.support;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geezee.api.auth.service.Totp;
import com.geezee.api.config.ApiRateLimits;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.*;
import com.geezee.api.payments.service.PaystackWebhookService;
import java.time.Instant;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;

/** Shared stack for API journeys: real HTTP, real Postgres, fake Paystack and SES. */
public abstract class ApiE2eTest {
    protected static final String ADMIN = "owner@geezee.test";
    protected static final String PASSWORD = "correct-horse-battery";
    protected static final int DELIVERY_FEE = 350_000;
    protected static final FakeProviders providers = new FakeProviders();
    private static final String PAYSTACK_SECRET = "rk_test_fake_e2e_only";
    private static final String PAYSTACK_WEBHOOK_SECRET = "whsec_fake_e2e_only";
    private static final String DATABASE = "geezee_e2e";

    @LocalServerPort int port;
    @Autowired protected JdbcTemplate db;
    @Autowired ApiRateLimits limits;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    public record Response(int status, JsonNode body, String text) {
        public Response expect(int expected) {
            assertEquals(expected, status, () -> "HTTP status, body was " + text);
            return this;
        }
        public String message() { return body == null ? "" : body.path("message").asText(); }
    }

    @DynamicPropertySource
    static void stack(DynamicPropertyRegistry p) {
        System.setProperty("aws.endpointUrlSesV2", providers.url());
        System.setProperty("aws.accessKeyId", "fake");
        System.setProperty("aws.secretAccessKey", "fake");
        p.add("spring.datasource.url", () -> System.getenv().getOrDefault("E2E_DATABASE_URL", "jdbc:postgresql://127.0.0.1:5436/" + DATABASE));
        p.add("spring.datasource.username", () -> "geezee");
        p.add("spring.datasource.password", () -> System.getenv().getOrDefault("E2E_DATABASE_PASSWORD", "geezee"));
        p.add("spring.flyway.enabled", () -> true);
        p.add("geezee.stage", () -> "e2e");
        p.add("geezee.auth.secret", () -> "e2e-only-signing-secret-32-bytes-long");
        p.add("geezee.auth.admin-emails", () -> ADMIN);
        p.add("geezee.auth.scrypt-log-n", () -> 14);
        p.add("geezee.auth.google-client-id", () -> FakeProviders.GOOGLE_CLIENT);
        p.add("geezee.auth.google-keys-url", () -> providers.url() + "/google-keys");
        p.add("geezee.auth.pwned-passwords-url", providers::url);
        p.add("geezee.paystack.secret", () -> PAYSTACK_SECRET);
        p.add("geezee.paystack.webhook-signing-secret", () -> PAYSTACK_WEBHOOK_SECRET);
        p.add("geezee.paystack.api-url", providers::url);
        p.add("geezee.paystack.callback-base-url", () -> "http://shop.test");
        p.add("geezee.storefront-url", () -> "http://shop.test");
        p.add("geezee.email.enabled", () -> true);
        p.add("geezee.media.bucket", () -> "geezee-e2e");
        p.add("geezee.media.cdn-base-url", () -> "https://media.test");
    }

    @BeforeAll
    void cleanStack() {
        assertEquals(DATABASE, db.queryForObject("select current_database()", String.class), "refusing to wipe another database");
        db.execute("""
                delete from sales;
                delete from payment_plans where id<>'full';
                truncate orders, order_items, order_refunds, journal_entries, journal_lines, locations, products, product_variants,
                  product_media, product_collections, product_waitlist, product_reviews, wishlist_items, collections, customer_addresses, users, refresh_tokens, payment_webhook_inbox,
                  shop_settings, geo_countries, geo_subdivisions, geo_localities cascade
                """);
        db.execute("""
                insert into geo_countries(code,name) values ('NG','Nigeria');
                insert into geo_subdivisions(id,country_code,code,name) values ('ng-la','NG','LA','Lagos'),('ng-oy','NG','OY','Oyo');
                insert into geo_localities(id,subdivision_id,name,geoname_id,latitude,longitude)
                  values ('lekki','ng-la','Lekki',1,6.44,3.47),('ikeja','ng-la','Ikeja',2,6.6,3.35),('ibadan','ng-oy','Ibadan',3,7.38,3.9);
                insert into collections(id,slug,name,sort_order) values ('c1','classic','Classic',1),('c2','elite','Elite',2);
                """);
        db.update("insert into shop_settings(id,default_delivery_fee_kobo) values ('default',?)", DELIVERY_FEE);
        providers.reset();
        clearRateLimits();
    }

    protected void clearRateLimits() { ((Map<?, ?>) ReflectionTestUtils.getField(limits, "windows")).clear(); }

    // --- HTTP -------------------------------------------------------------------------------------------------

    protected Response get(String path) { return get(path, null); }
    protected Response get(String path, String token) { return send("GET", path, null, token, Map.of()); }
    protected Response post(String path, Object body) { return post(path, body, null); }
    protected Response post(String path, Object body, String token) { return send("POST", path, body, token, Map.of()); }
    protected Response patch(String path, Object body, String token) { return send("PATCH", path, body, token, Map.of()); }
    protected Response put(String path, Object body, String token) { return send("PUT", path, body, token, Map.of()); }
    protected Response delete(String path, String token) { return send("DELETE", path, null, token, Map.of()); }

    protected Response send(String method, String path, Object body, String token, Map<String, String> headers) {
        try {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(body instanceof String raw ? raw : json.writeValueAsString(body)));
            if (body != null) request.header("Content-Type", "application/json");
            if (token != null) request.header("Authorization", "Bearer " + token);
            headers.forEach(request::header);
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JourneyReport.record(method, path, response.statusCode());
            JsonNode parsed = null;
            try { parsed = json.readTree(response.body()); } catch (Exception notJson) { /* CSV or empty body */ }
            return new Response(response.statusCode(), parsed, response.body());
        } catch (Exception ex) { throw new AssertionError(method + " " + path + " failed", ex); }
    }

    // --- Actors and fixtures ------------------------------------------------------------------------------------

    protected JsonNode signUp(String email) {
        return post("/auth/sign-up", Map.of("email", email, "password", PASSWORD, "phone", "08031234567", "givenName", "Ada", "familyName", "Obi"))
                .expect(201).body().path("tokens");
    }
    /** Admin addresses must always confirm the emailed code, then turn on two-step sign-in. */
    protected String adminToken() {
        signUp(ADMIN);
        var confirmed = post("/auth/confirm-email", Map.of("email", ADMIN, "code", emailedCode(ADMIN))).expect(200).body();
        var token = secondFactor(confirmed.path("accessToken").asText()).token();
        providers.mails.clear();
        return token;
    }
    protected record SecondFactor(String token, String code) {}
    /** Turns on two-step sign-in, as the owner must before the dashboard opens. */
    protected SecondFactor secondFactor(String token) {
        var secret = post("/me/second-factor/setup", Map.of("password", PASSWORD), token).expect(200).body().path("secret").asText();
        var code = Totp.code(Totp.fromBase32(secret), Totp.step(Instant.now()));
        var on = post("/me/second-factor/enable", Map.of("code", code), token).expect(200).body();
        return new SecondFactor(on.path("tokens").path("accessToken").asText(), code);
    }
    protected String emailedCode(String to) {
        var mail = providers.mails.stream().filter(m -> m.to().equals(to)).reduce((a, b) -> b).orElseThrow();
        var code = java.util.regex.Pattern.compile("\\b\\d{6}\\b").matcher(mail.text());
        assertTrue(code.find(), "email has a code");
        return code.group();
    }

    /** The key in the tracking link of the newest email that has one. */
    protected String emailedKey(String to) {
        return providers.mails.stream().filter(m -> m.to().equals(to) && m.text().contains("#key=")).reduce((a, b) -> b).orElseThrow()
                .text().replaceFirst("(?s).*#key=(\\S+).*", "$1");
    }

    protected static Map<String, Object> variant(String sku, int priceKobo, int stock) {
        return map("sku", sku, "label", sku.toUpperCase(Locale.ROOT), "length", "18\"", "density", "200%",
                "priceKobo", priceKobo, "stock", stock);
    }
    protected static Map<String, Object> product(String slug, String status, Object... variants) {
        return map("slug", slug, "name", "Wig " + slug, "description", "Soft body wave", "texture", "wavy", "colour", "1B",
                "laceType", "13x6", "status", status, "collectionSlugs", List.of("classic"), "variants", List.of(variants));
    }
    protected static Map<String, Object> map(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }
    protected static Map<String, Object> with(Map<String, Object> source, Object... pairs) {
        var copy = new LinkedHashMap<>(source);
        copy.putAll(map(pairs));
        return copy;
    }
    protected static Map<String, Object> order(String variantId, int quantity) {
        return map("customerName", "Ada Obi", "customerPhone", "08031234567", "customerEmail", "ada@example.test",
                "idempotencyKey", UUID.randomUUID().toString(),
                "delivery", map("country", "Nigeria", "state", "Lagos", "city", "Lekki", "address", "12 Admiralty Way"),
                "lines", List.of(map("variantId", variantId, "quantity", quantity)));
    }
    protected int stock(String variantId) {
        return db.queryForObject("select stock from product_variants where id=?", Integer.class, variantId);
    }
    protected String orderStatus(String id) { return db.queryForObject("select status from orders where id=?", String.class, id); }

    // --- Paystack webhooks ----------------------------------------------------------------------------------------

    protected Response webhook(String event, String status, String reference, long amount, long id, String orderId) {
        return signedWebhook(map("event", event, "data", map("id", id, "status", status, "reference", reference, "amount", amount,
                "metadata", orderId == null ? "" : map("orderId", orderId))));
    }
    protected Response signedWebhook(Object payload) {
        try {
            var raw = json.writeValueAsString(payload);
            var bytes = raw.getBytes(StandardCharsets.UTF_8);
            var header = PaystackWebhookService.formatPaystackSignatureHeader(
                    Instant.now().getEpochSecond(), bytes, PAYSTACK_WEBHOOK_SECRET);
            return send("POST", "/webhooks/paystack", raw, null, Map.of("Paystack-Signature", header));
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
