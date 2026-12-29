package com.geezee.api.e2e.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Local stand-ins for Paystack and Amazon SES, reached over HTTP like the real ones. */
public final class FakeProviders {
    public record Transaction(String status, long amount, long id) {}
    public record Mail(String to, String subject, String html, String text) {}

    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;
    public final Map<String, JsonNode> initialized = new ConcurrentHashMap<>();
    public final Map<String, Transaction> transactions = new ConcurrentHashMap<>();
    public final List<Map<String, Object>> settlements = new CopyOnWriteArrayList<>();
    public final List<Map<String, Object>> refundsIssued = new CopyOnWriteArrayList<>();
    public volatile boolean refundReject;
    public volatile String refundRejectMessage = "Paystack refused the refund";
    public final List<Mail> mails = new CopyOnWriteArrayList<>();
    public volatile boolean mailDown;

    FakeProviders() {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); }
        catch (IOException ex) { throw new IllegalStateException(ex); }
        server.setExecutor(Executors.newCachedThreadPool(task -> {
            var thread = new Thread(task, "fake-providers");
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/transaction/initialize", this::initialize);
        server.createContext("/transaction/verify/", this::verify);
        server.createContext("/settlement", x -> reply(x, 200, Map.of("status", true, "data", settlements,
                "meta", Map.of("pageCount", 1))));
        server.createContext("/refund", this::refund);
        server.createContext("/v2/email/outbound-emails", this::email);
        server.start();
    }

    public String url() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    public void reset() {
        initialized.clear(); transactions.clear(); settlements.clear(); refundsIssued.clear(); mails.clear();
        mailDown = false; refundReject = false;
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
        var body = json.readTree(x.getRequestBody());
        if (refundReject) {
            reply(x, 400, Map.of("status", false, "message", refundRejectMessage));
            return;
        }
        long id = refundsIssued.size() + 900L;
        var row = new java.util.LinkedHashMap<String, Object>();
        row.put("transaction", body.path("transaction").asText());
        row.put("amount", body.path("amount").asLong());
        row.put("currency", body.path("currency").asText("NGN"));
        refundsIssued.add(row);
        reply(x, 200, Map.of("status", true, "message", "Refund initiated", "data",
                Map.of("id", id, "status", "pending", "amount", body.path("amount").asLong())));
    }

    private void verify(HttpExchange x) throws IOException {
        var path = x.getRequestURI().getPath();
        var transaction = transactions.get(path.substring(path.lastIndexOf('/') + 1));
        if (transaction == null) reply(x, 404, Map.of("status", false, "message", "Transaction reference not found."));
        else reply(x, 200, Map.of("status", true, "data", Map.of("status", transaction.status(),
                "amount", transaction.amount(), "id", transaction.id())));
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
