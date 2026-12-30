package com.geezee.api.auth.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.domain.RefreshToken;
import com.geezee.api.auth.repository.RefreshTokenRepository;
import com.geezee.api.auth.web.TokenResponse;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.service.UsersService;
import com.geezee.api.web.ApiStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenService {
    private static final String ISSUER = "geezee-api";
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private final RefreshTokenRepository tokens;
    private final UsersService users;
    private final GeezeeProperties config;
    private final ObjectMapper json;

    public TokenService(RefreshTokenRepository tokens, UsersService users, GeezeeProperties config, ObjectMapper json) {
        this.tokens = tokens; this.users = users; this.config = config; this.json = json;
    }

    @Transactional
    public TokenResponse issue(User user, boolean secondFactor) {
        tokens.lockUser(user.id());
        tokens.deleteExpired(user.id());
        var claims = json.createObjectNode();
        var methods = claims.putArray("amr").add("pwd");
        if (secondFactor) methods.add("otp");
        return create(user.id(), random(32), Instant.now().plus(90, ChronoUnit.DAYS), claims, user);
    }

    @Transactional(noRollbackFor = ApiStatusException.class)
    public TokenResponse refresh(String token) {
        var record = load(token);
        if (record == null || record.familyRevoked()) throw invalid("Refresh token invalid");
        if (record.usedAt() != null) {
            tokens.revokeFamily(record.familyId());
            throw invalid("Refresh token reused");
        }
        Instant now = Instant.now(), familyExpiry = millis(record.familyExpiresAt());
        if (!now.isBefore(familyExpiry) || !now.isBefore(millis(record.expiresAt())))
            throw invalid("Refresh token expired");
        var user = users.findById(record.userId());
        if (user == null) throw invalid("Refresh token invalid");
        var result = create(record.userId(), record.familyId(), familyExpiry, record.claims(), user);
        tokens.markUsed(record.id());
        return result;
    }

    @Transactional
    public void revoke(String token) {
        var row = load(token);
        if (row != null) tokens.revokeFamily(row.familyId());
    }

    @Transactional
    /** Ends every session at once. A user read before this has the old version, so read it again before issuing. */
    public void revokeAll(String userId) {
        tokens.lockUser(userId);
        tokens.revokeUser(userId);
    }

    private RefreshToken load(String token) {
        if (!token.matches("[A-Za-z0-9_-]{43}")) return null;
        String id = hash(token);
        var initial = tokens.findFamily(id);
        if (initial == null) return null;
        // Serialize refresh and revoke across both the current token and its ancestors.
        tokens.lockUser(initial.userId());
        tokens.lockFamily(initial.familyId());
        return tokens.lockToken(id);
    }

    private TokenResponse create(String id, String family, Instant familyExpiry, JsonNode claims, User user) {
        var token = random(32);
        var now = Instant.now();
        var refreshExpiry = now.plus(30, ChronoUnit.DAYS);
        if (refreshExpiry.isAfter(familyExpiry)) refreshExpiry = familyExpiry;
        long ttl = config.auth().accessTtl().toSeconds();
        var body = claims instanceof ObjectNode object ? object.deepCopy() : json.createObjectNode();
        body.put("sub", id).put("sv", user.sessionVersion()).put("iat", now.getEpochSecond()).put("exp", now.getEpochSecond() + ttl)
                .put("jti", random(16)).put("iss", ISSUER).put("aud", ISSUER);
        String prefix = encode("{\"alg\":\"HS256\",\"typ\":\"JWT\"}") + "." + encode(body.toString());
        var signed = prefix + "." + B64.encodeToString(sign(prefix));
        tokens.insert(hash(token), family, id, now, refreshExpiry, familyExpiry, claims);
        return new TokenResponse(signed, token, ttl, UsersService.profile(user));
    }

    public Optional<SessionUser> authenticate(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) return Optional.empty();
        String subject;
        int version;
        boolean secondFactor = false;
        try {
            var parts = authorization.substring(7).trim().split("\\.", -1);
            if (parts.length != 3 || !MessageDigest.isEqual(sign(parts[0] + "." + parts[1]),
                    Base64.getUrlDecoder().decode(parts[2]))) return Optional.empty();
            var header = decode(parts[0]);
            var payload = decode(parts[1]);
            var exp = payload.path("exp");
            var nbf = payload.path("nbf");
            long now = Instant.now().getEpochSecond();
            if (!"HS256".equals(header.path("alg").textValue()) || header.has("crit")
                    || !ISSUER.equals(payload.path("iss").textValue()) || !validAudience(payload.path("aud"))
                    || !exp.isNumber() || now >= exp.longValue() || nbf.isNumber() && now < nbf.longValue())
                return Optional.empty();
            subject = payload.path("sub").textValue();
            if (subject == null || subject.isEmpty()) return Optional.empty();
            // Tokens from before session versions have none, and count as the first.
            version = payload.path("sv").asInt(0);
            for (var method : payload.path("amr")) secondFactor |= "otp".equals(method.textValue());
        } catch (Exception ex) { return Optional.empty(); }
        var user = users.findById(subject);
        if (user == null || user.sessionVersion() != version) return Optional.empty();
        return Optional.of(UsersService.session(user, secondFactor));
    }

    private static boolean validAudience(JsonNode audience) {
        if (ISSUER.equals(audience.textValue())) return true;
        if (audience.isArray()) for (var item : audience) if (ISSUER.equals(item.textValue())) return true;
        return false;
    }

    private JsonNode decode(String value) throws java.io.IOException {
        return json.readTree(Base64.getUrlDecoder().decode(value));
    }

    private static Instant millis(Instant instant) { return instant.truncatedTo(ChronoUnit.MILLIS); }

    private byte[] sign(String value) {
        var secret = config.auth().secret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32)
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes");
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    private static String hash(String token) {
        try { return B64.encodeToString(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    private static String random(int n) { var bytes = new byte[n]; PasswordHash.RANDOM.nextBytes(bytes); return B64.encodeToString(bytes); }
    private static String encode(String text) { return B64.encodeToString(text.getBytes(StandardCharsets.UTF_8)); }
    private static ApiStatusException invalid(String message) {
        return new ApiStatusException(HttpStatus.UNAUTHORIZED, message);
    }
}
