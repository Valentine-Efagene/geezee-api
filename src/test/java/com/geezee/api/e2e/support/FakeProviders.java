package com.geezee.api.e2e.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Local stand-ins for Paystack and Amazon SES, reached over HTTP like the real ones. */
public final class FakeProviders {
    /** {@code fees} is null when Paystack leaves it out. */
    public record Transaction(String status, long amount, long id, Integer fees) {
        public Transaction(String status, long amount, long id) { this(status, amount, id, null); }
    }
    public record Mail(String to, String subject, String html, String text) {}

    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;
    public final Map<String, JsonNode> initialized = new ConcurrentHashMap<>();
    public final Map<String, Transaction> transactions = new ConcurrentHashMap<>();
    public final List<Map<String, Object>> settlements = new CopyOnWriteArrayList<>();
    public final List<Map<String, Object>> refundsIssued = new CopyOnWriteArrayList<>();
    /** Never reused, as at Paystack, even when a test clears the list. */
    private final java.util.concurrent.atomic.AtomicLong nextRefund = new java.util.concurrent.atomic.AtomicLong(900);
    /** ANSWER_LOST creates the refund and then errors; DOWN errors without creating it. */
    public enum RefundMode { OK, REJECT, ANSWER_LOST, DOWN }
    public volatile RefundMode refundMode = RefundMode.OK;
    public volatile boolean refundListDown;
    /** Refuses refunds once this many exist. Below 0 for no limit. */
    public volatile int refuseRefundsAfter = -1;
    public volatile String refundRejectMessage = "Paystack refused the refund";
    public final List<Mail> mails = new CopyOnWriteArrayList<>();
    public volatile boolean mailDown;
    /** SHA-1 of leaked passwords, in capitals. */
    public final List<String> leaked = new CopyOnWriteArrayList<>();
    /** What the leak check was asked: it must never be more than five characters. */
    public final List<String> leakChecks = new CopyOnWriteArrayList<>();
    public enum LeakMode { OK, DOWN, SLOW }
    public volatile LeakMode leakMode = LeakMode.OK;

    public static final String GOOGLE_CLIENT = "geezee-e2e.apps.googleusercontent.com";
    private final RSAKey googleKey = rsaKey(), strangerKey = rsaKey();

    private static RSAKey rsaKey() {
        try { return new RSAKeyGenerator(2048).keyID("google-1").generate(); }
        catch (JOSEException ex) { throw new IllegalStateException(ex); }
    }

    /** What Google's button hands the browser. {@code fault} is forged, audience, issuer, expired or null. */
    public String googleToken(String subject, String email, boolean verified, String fault) {
        var claims = new JWTClaimsSet.Builder().subject(subject).claim("email", email).claim("email_verified", verified).claim("name", "Tola Ade")
                .issuer("issuer".equals(fault) ? "https://evil.test" : "https://accounts.google.com")
                .audience("audience".equals(fault) ? "another-app" : GOOGLE_CLIENT)
                .expirationTime(Date.from(Instant.now().plusSeconds("expired".equals(fault) ? -600 : 600))).build();
        try {
            var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("google-1").build(), claims);
            token.sign(new RSASSASigner("forged".equals(fault) ? strangerKey : googleKey));
            return token.serialize();
        } catch (JOSEException ex) { throw new IllegalStateException(ex); }
    }

    FakeProviders() {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); }
        catch (IOException ex) { throw new IllegalStateException(ex); }
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            var thread = new Thread(task, "fake-providers");
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/transaction/initialize", this::initialize);
        server.createContext("/transaction/verify/", x -> transaction(x, transactions.get(lastPart(x))));
        server.createContext("/transaction/", x -> transaction(x, transactions.values().stream()
                .filter(t -> lastPart(x).equals(String.valueOf(t.id()))).findFirst().orElse(null)));
        server.createContext("/settlement", x -> reply(x, 200, Map.of("status", true, "data", settlements,
                "meta", Map.of("pageCount", 1))));
        server.createContext("/refund", this::refund);
        server.createContext("/v2/email/outbound-emails", this::email);
        server.createContext("/google-keys", x -> reply(x, 200, new JWKSet(googleKey.toPublicJWK()).toJSONObject()));
        server.createContext("/range/", this::range);
        server.start();
    }

    public String url() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    public void reset() {
        initialized.clear(); transactions.clear(); settlements.clear(); refundsIssued.clear(); mails.clear();
        mailDown = false; refundMode = RefundMode.OK; refundListDown = false; refuseRefundsAfter = -1;
        leaked.clear(); leakChecks.clear(); leakMode = LeakMode.OK;
    }

    private void range(HttpExchange x) throws IOException {
        String prefix = x.getRequestURI().getPath().substring("/range/".length());
        leakChecks.add(prefix);
        if (leakMode == LeakMode.DOWN) { reply(x, 503, Map.of()); return; }
        if (leakMode == LeakMode.SLOW) {
            try { Thread.sleep(4000); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        }
        var lines = new StringBuilder("0018A45C4D1DEF81644B54AB7F969B88D65:12\r\n");
        // A padded entry counts 0 times, so it is not a leak.
        lines.append(sha1("padding-only-password").substring(5)).append(":0\r\n");
        for (var hash : leaked) if (hash.startsWith(prefix)) lines.append(hash.substring(5)).append(":3\r\n");
        var bytes = lines.toString().getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(200, bytes.length);
        x.getResponseBody().write(bytes);
        x.close();
    }

    public static String sha1(String password) {
        try {
            return java.util.HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("SHA-1")
                    .digest(password.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    /** Paystack refuses a reference it has seen before, whatever became of the first attempt. */
    private void initialize(HttpExchange x) throws IOException {
        var body = json.readTree(x.getRequestBody());
        var reference = body.path("reference").asText();
        if (initialized.putIfAbsent(reference, body) != null) {
            reply(x, 400, Map.of("status", false, "message", "Duplicate Transaction Reference", "code", "duplicate_reference"));
            return;
        }
        reply(x, 200, Map.of("status", true, "data", Map.of("authorization_url", url() + "/pay/" + reference, "reference", reference)));
    }

    private void refund(HttpExchange x) throws IOException {
        if ("GET".equals(x.getRequestMethod())) { listRefunds(x); return; }
        var body = json.readTree(x.getRequestBody());
        if (refundMode == RefundMode.DOWN) { reply(x, 502, Map.of("message", "Bad gateway")); return; }
        if (refundMode == RefundMode.REJECT || refuseRefundsAfter >= 0 && refundsIssued.size() >= refuseRefundsAfter) {
            reply(x, 400, Map.of("status", false, "message", refundRejectMessage));
            return;
        }
        var reference = body.path("reference").asText();
        if (refundsIssued.stream().anyMatch(r -> reference.equals(r.get("reference")))) {
            reply(x, 409, Map.of("status", false, "message", "A refund with reference " + reference + " already exists"));
            return;
        }
        var row = addRefund(reference, body.path("transaction").asLong(), body.path("amount").asLong(), "pending");
        if (refundMode == RefundMode.ANSWER_LOST) { reply(x, 504, Map.of("message", "Gateway timeout")); return; }
        reply(x, 200, Map.of("status", true, "message", "Refund has been queued for processing", "data", row));
    }

    /** A refund the owner starts on Paystack's site, so its reference is not one of ours. */
    public void dashboardRefund(long transaction, long amount, String status) {
        addRefund("dashboard-" + refundsIssued.size(), transaction, amount, status);
    }

    private Map<String, Object> addRefund(String reference, long transaction, long amount, String status) {
        var row = new ConcurrentHashMap<String, Object>(Map.of("id", nextRefund.getAndIncrement(), "reference", reference,
                "transaction", transaction, "amount", amount, "currency", "NGN", "status", status));
        refundsIssued.add(row);
        return row;
    }

    private void listRefunds(HttpExchange x) throws IOException {
        if (refundListDown) { reply(x, 502, Map.of("message", "Bad gateway")); return; }
        var query = String.valueOf(x.getRequestURI().getQuery());
        var rows = refundsIssued.stream().filter(r -> !query.startsWith("reference=") || query.equals("reference=" + r.get("reference"))).toList();
        reply(x, 200, Map.of("status", true, "message", "Refunds retrieved", "data", rows, "meta", Map.of("pageCount", 1)));
    }

    private static String lastPart(HttpExchange x) {
        var path = x.getRequestURI().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private void transaction(HttpExchange x, Transaction transaction) throws IOException {
        if (transaction == null) reply(x, 404, Map.of("status", false, "message", "Transaction reference not found."));
        else {
            var data = new java.util.HashMap<String, Object>(Map.of("status", transaction.status(), "amount", transaction.amount(), "id", transaction.id()));
            data.put("fees", transaction.fees());
            reply(x, 200, Map.of("status", true, "data", data));
        }
    }

    private void email(HttpExchange x) throws IOException {
        var body = json.readTree(x.getRequestBody());
        if (mailDown) { reply(x, 400, Map.of("message", "Email address is not verified.")); return; }
        var simple = body.path("Content").path("Simple");
        var to = new ArrayList<String>();
        body.path("Destination").path("ToAddresses").forEach(a -> to.add(a.asText()));
        mails.add(new Mail(String.join(",", to), simple.path("Subject").path("Data").asText(),
                simple.path("Body").path("Html").path("Data").asText(), simple.path("Body").path("Text").path("Data").asText()));
        reply(x, 200, Map.of("MessageId", "fake-" + mails.size()));
    }

    private void reply(HttpExchange x, int status, Object body) throws IOException {
        var bytes = json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "application/json");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
        x.close();
    }
}
