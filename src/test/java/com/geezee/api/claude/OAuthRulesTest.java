package com.geezee.api.claude;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.claude.service.OAuthRules;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class OAuthRulesTest {
    @Test void codesOnlyGoToClaude() {
        for (var good : new String[] {"https://claude.ai/api/mcp/auth_callback", "https://claude.com/api/mcp/auth_callback", "http://localhost:51234/callback", "http://127.0.0.1/callback"})
            assertTrue(OAuthRules.mayRedirectTo(good), good);
        for (var bad : new String[] {null, "", "https://claude.ai.evil.test/api/mcp/auth_callback", "https://claude.ai/api/mcp/auth_callback?x=1", "https://evil.test/callback",
                "http://localhost:51234/callback/../x", "http://localhost@evil.test/callback", "https://localhost/callback"})
            assertFalse(OAuthRules.mayRedirectTo(bad), bad);
    }

    /** The example in RFC 7636. */
    @Test void provesTheVerifier() {
        var challenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
        assertTrue(OAuthRules.proves("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", challenge));
        assertFalse(OAuthRules.proves("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXx", challenge));
        assertFalse(OAuthRules.proves(null, challenge));
        assertFalse(OAuthRules.proves("short", challenge));
    }

    @Test void redirectsEscapeWhatTheyCarry() {
        var params = new TreeMap<>(Map.of("code", "a", "state", "x&y=1 #"));
        assertEquals("http://localhost/callback?code=a&state=x%26y%3D1+%23", OAuthRules.redirect("http://localhost/callback", params));
    }
}
