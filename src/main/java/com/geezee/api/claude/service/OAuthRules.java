package com.geezee.api.claude.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The fixed parts of signing in: where codes may be sent, and how they are proved. */
public final class OAuthRules {
    private static final Set<String> HOSTED = Set.of("https://claude.ai/api/mcp/auth_callback", "https://claude.com/api/mcp/auth_callback");
    /** Claude Code listens on the owner's own computer, on any port. */
    private static final Pattern THIS_COMPUTER = Pattern.compile("http://(?:localhost|127\\.0\\.0\\.1)(?::\\d{1,5})?/callback");
    private static final Pattern CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern VERIFIER = Pattern.compile("[A-Za-z0-9._~-]{43,128}");
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final SecureRandom RANDOM = new SecureRandom();

    private OAuthRules() {}

    public static boolean onThisComputer(String uri) { return THIS_COMPUTER.matcher(uri).matches(); }

    /** Exact matches only, so a code is never sent anywhere else. */
    public static boolean mayRedirectTo(String uri) { return uri != null && (HOSTED.contains(uri) || onThisComputer(uri)); }

    public static boolean validChallenge(String value) { return value != null && CHALLENGE.matcher(value).matches(); }

    public static boolean proves(String verifier, String challenge) {
        if (verifier == null || !VERIFIER.matcher(verifier).matches()) return false;
        return MessageDigest.isEqual(hash(verifier).getBytes(StandardCharsets.US_ASCII), challenge.getBytes(StandardCharsets.US_ASCII));
    }

    public static String secret() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return B64.encodeToString(bytes);
    }

    /** SHA-256, which is also what an S256 challenge is. */
    public static String hash(String value) {
        try { return B64.encodeToString(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }

    /** Leaves out parameters with no value. */
    public static String redirect(String uri, Map<String, String> params) {
        var url = new StringBuilder(uri);
        char join = '?';
        for (var p : params.entrySet()) {
            if (p.getValue() == null || p.getValue().isEmpty()) continue;
            url.append(join).append(p.getKey()).append('=').append(URLEncoder.encode(p.getValue(), StandardCharsets.UTF_8));
            join = '&';
        }
        return url.toString();
    }
}
