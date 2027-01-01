package com.geezee.api.claude.service;

import com.geezee.api.claude.domain.ClaudeRows.*;
import com.geezee.api.claude.repository.ClaudeRepository;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.domain.UserRole;
import com.geezee.api.users.repository.UserRepository;
import com.geezee.api.web.NotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Signing Claude in, and who is connected. Claude's tokens are random and open nothing but {@code /mcp}. */
@Service
public class ClaudeConnections {
    /** One fixed public client. Registering hands it back and creates nothing. */
    public static final String CLIENT_ID = "claude", SCOPE = "read", MCP_PATH = "/mcp", OAUTH_PATH = "/connectors/claude/oauth";
    private static final Duration REQUEST = Duration.ofMinutes(10), CODE = Duration.ofMinutes(1), ACCESS = Duration.ofHours(1);
    /** The owner approves it again after this, however much it is used. */
    private static final Duration CONNECTION = Duration.ofDays(30);
    /** If our reply was lost, Claude may use its last refresh token again for this long. */
    private static final Duration RETRY = Duration.ofMinutes(1);
    private static final Logger LOG = LoggerFactory.getLogger("ClaudeConnectorAccess");

    public record Tokens(String accessToken, long expiresIn, String refreshToken) {}

    private final ClaudeRepository rows;
    private final UserRepository users;
    private final GeezeeProperties config;

    public ClaudeConnections(ClaudeRepository rows, UserRepository users, GeezeeProperties config) {
        this.rows = rows; this.users = users; this.config = config;
    }

    // --- Settings ------------------------------------------------------------------------------------------------

    public Settings settings() { return rows.settings(); }

    public String mcpUrl() { return config.publicApiUrl() + MCP_PATH; }

    public void save(Settings settings, String actor) {
        rows.save(settings);
        LOG.info("settings enabled={} shareContacts={} by={}", settings.enabled(), settings.shareContacts(), actor);
    }

    /** While it is off, its addresses do not exist. */
    public void requireOn() { if (!rows.settings().enabled()) throw new NotFoundException("Not found"); }

    public List<Connection> connected() { return rows.live(); }

    public void disconnect(String id, String actor) {
        if (!rows.revoke(id)) throw new NotFoundException("Connection not found");
        LOG.info("disconnected connection={} by={}", id, actor);
    }

    // --- Signing in ----------------------------------------------------------------------------------------------

    /** Checks Claude's request, and returns where the browser goes next. */
    public String start(Map<String, String> query) {
        var redirectUri = query.get("redirect_uri");
        // Until both are known to be right, nothing is sent to the address given.
        if (!CLIENT_ID.equals(query.get("client_id"))) throw new OAuthError("invalid_client", "Unknown client_id");
        if (!OAuthRules.mayRedirectTo(redirectUri)) throw new OAuthError("invalid_request", "redirect_uri is not allowed");
        var state = query.get("state");
        if (state != null && state.length() > 2048) throw new OAuthError("invalid_request", "state is too long");
        if (!"code".equals(query.get("response_type"))) return refused(redirectUri, "unsupported_response_type", "response_type must be code", state);
        if (!"S256".equals(query.get("code_challenge_method")) || !OAuthRules.validChallenge(query.get("code_challenge")))
            return refused(redirectUri, "invalid_request", "An S256 code_challenge is required", state);
        if (!forThisShop(query.get("resource"))) return refused(redirectUri, "invalid_target", "resource must be this connector", state);
        var id = UUID.randomUUID().toString();
        rows.open(id, redirectUri, query.get("code_challenge"), state, Instant.now().plus(REQUEST));
        return config.storeUrl() + "/connect/claude?request=" + id;
    }

    /** What is asking to connect. */
    public String clientName(String requestId) { return clientName(waiting(requestId)); }

    /** Records the owner's answer once, and returns the address that finishes signing in. */
    public String decide(String requestId, boolean approve, String userId) {
        var request = waiting(requestId);
        var code = approve ? OAuthRules.secret() : null;
        if (!rows.decide(requestId, userId, code == null ? null : OAuthRules.hash(code), code == null ? null : Instant.now().plus(CODE)))
            throw gone();
        var params = new HashMap<String, String>();
        params.put("state", request.state());
        params.put(approve ? "code" : "error", approve ? code : "access_denied");
        return OAuthRules.redirect(request.redirectUri(), params);
    }

    /** A wrong or repeated code can end a connection, and that must be kept. */
    @Transactional(noRollbackFor = OAuthError.class)
    public Tokens exchange(Map<String, String> body) {
        if (!CLIENT_ID.equals(body.get("client_id"))) throw new OAuthError("invalid_client", "Unknown client_id");
        if (!forThisShop(body.get("resource"))) throw new OAuthError("invalid_target", "resource must be this connector");
        var type = body.getOrDefault("grant_type", "");
        return switch (type) {
            case "authorization_code" -> redeem(body);
            case "refresh_token" -> refresh(body.getOrDefault("refresh_token", ""));
            default -> throw new OAuthError("unsupported_grant_type", "Unsupported grant_type");
        };
    }

    private Tokens redeem(Map<String, String> body) {
        var invalid = new OAuthError("invalid_grant", "The sign-in code is not valid");
        var request = rows.lockByCode(OAuthRules.hash(body.getOrDefault("code", "")));
        if (request == null) throw invalid;
        if (request.redeemedAt() != null) {
            // A code seen twice may have been stolen, so what it opened ends.
            if (request.connectionId() != null) rows.revoke(request.connectionId());
            throw invalid;
        }
        if (!Instant.now().isBefore(request.codeExpiresAt()) || !request.redirectUri().equals(body.get("redirect_uri"))
                || !OAuthRules.proves(body.get("code_verifier"), request.codeChallenge())) throw invalid;
        var owner = owner(request.userId());
        if (owner == null) throw invalid;
        var tokens = tokens();
        var id = UUID.randomUUID().toString();
        rows.connect(id, owner.id(), clientName(request), owner.sessionVersion(), hashes(tokens), Instant.now().plus(CONNECTION));
        rows.redeemed(request.id(), id);
        LOG.info("connected connection={} user={}", id, owner.id());
        return tokens;
    }

    private Tokens refresh(String token) {
        var invalid = new OAuthError("invalid_grant", "Sign in again");
        if (token.isEmpty()) throw invalid;
        var hash = OAuthRules.hash(token);
        var c = rows.lockByRefreshToken(hash);
        if (c == null || c.revokedAt() != null || !Instant.now().isBefore(c.expiresAt())) throw invalid;
        if (!hash.equals(c.refreshTokenHash()) && c.refreshedAt().plus(RETRY).isBefore(Instant.now())) {
            rows.revoke(c.id());
            throw invalid;
        }
        if (!stillOwner(c)) throw invalid;
        var tokens = tokens();
        rows.rotate(c.id(), hashes(tokens));
        return tokens;
    }

    /** Null when Claude has to sign in again. Checked on every call, so changing the password ends it at once. */
    public Session authenticate(String token) {
        var settings = rows.settings();
        var c = rows.byAccessToken(OAuthRules.hash(token));
        if (c == null || !settings.enabled() || !stillOwner(c)) return null;
        rows.used(c.id());
        return new Session(c.id(), c.userId(), settings.shareContacts());
    }

    private boolean stillOwner(Connection c) {
        var owner = owner(c.userId());
        return owner != null && owner.sessionVersion() == c.sessionVersion();
    }

    /** The user, while they may open the dashboard. */
    private User owner(String id) {
        var user = users.findById(id);
        if (user == null || user.role() != UserRole.ADMIN) return null;
        return config.auth().requireAdminSecondFactor() && !user.hasSecondFactor() ? null : user;
    }

    private Request waiting(String id) {
        var request = rows.waiting(id);
        if (request == null) throw gone();
        return request;
    }

    private boolean forThisShop(String resource) { return resource == null || resource.replaceFirst("/$", "").equals(mcpUrl()); }

    private static String clientName(Request r) { return OAuthRules.onThisComputer(r.redirectUri()) ? "Claude Code on this computer" : "Claude"; }

    private static String refused(String uri, String error, String description, String state) {
        var params = new HashMap<String, String>();
        params.put("error", error); params.put("error_description", description); params.put("state", state);
        return OAuthRules.redirect(uri, params);
    }

    private static Tokens tokens() { return new Tokens(OAuthRules.secret(), ACCESS.toSeconds(), OAuthRules.secret()); }

    private static TokenHashes hashes(Tokens t) {
        return new TokenHashes(OAuthRules.hash(t.accessToken()), Instant.now().plus(ACCESS), OAuthRules.hash(t.refreshToken()));
    }

    private static NotFoundException gone() { return new NotFoundException("This request has expired. Connect again from Claude."); }
}
