package com.geezee.api.claude.web;

import static com.geezee.api.claude.service.ClaudeConnections.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.claude.service.ClaudeConnections;
import com.geezee.api.claude.service.OAuthError;
import com.geezee.api.claude.service.OAuthRules;
import com.geezee.api.config.GeezeeProperties;
import io.swagger.v3.oas.annotations.Hidden;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** How Claude signs in. Replies follow the OAuth specs, not the rest of the API. */
@Hidden
@RestController
class ClaudeOAuthController {
    private final ClaudeConnections connections;
    private final GeezeeProperties config;
    ClaudeOAuthController(ClaudeConnections connections, GeezeeProperties config) { this.connections = connections; this.config = config; }

    @GetMapping({"/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp"})
    Map<String, Object> resource() {
        connections.requireOn();
        return Map.of("resource", connections.mcpUrl(), "authorization_servers", List.of(config.publicApiUrl()),
                "scopes_supported", List.of(SCOPE), "bearer_methods_supported", List.of("header"), "resource_name", "Geezee");
    }

    @GetMapping("/.well-known/oauth-authorization-server")
    Map<String, Object> server() {
        connections.requireOn();
        var base = config.publicApiUrl();
        return Map.of("issuer", base, "authorization_endpoint", base + OAUTH_PATH + "/authorize", "token_endpoint", base + OAUTH_PATH + "/token",
                "registration_endpoint", base + OAUTH_PATH + "/register", "scopes_supported", List.of(SCOPE),
                "response_types_supported", List.of("code"), "grant_types_supported", List.of("authorization_code", "refresh_token"),
                "token_endpoint_auth_methods_supported", List.of("none"), "code_challenge_methods_supported", List.of("S256"));
    }

    /** Claude expects to register itself. Everyone gets the same client, so nothing is stored. */
    @PostMapping(OAUTH_PATH + "/register")
    ResponseEntity<Map<String, Object>> register(@RequestBody JsonNode body) {
        connections.requireOn();
        var uris = new ArrayList<String>();
        for (var uri : body.path("redirect_uris")) uris.add(uri.textValue());
        if (uris.isEmpty() || !uris.stream().allMatch(OAuthRules::mayRedirectTo))
            throw new OAuthError("invalid_redirect_uri", "Only Claude can connect here");
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("client_id", CLIENT_ID, "client_name", "Claude", "redirect_uris", uris,
                "grant_types", List.of("authorization_code", "refresh_token"), "response_types", List.of("code"),
                "token_endpoint_auth_method", "none", "scope", SCOPE));
    }

    @GetMapping(OAUTH_PATH + "/authorize")
    ResponseEntity<Void> authorize(@RequestParam Map<String, String> query) {
        connections.requireOn();
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).location(URI.create(connections.start(query))).build();
    }

    /** The body is a form, as OAuth asks. */
    @PostMapping(OAUTH_PATH + "/token")
    ResponseEntity<Map<String, Object>> token(@RequestParam Map<String, String> body) {
        connections.requireOn();
        var t = connections.exchange(body);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("access_token", t.accessToken(), "token_type", "Bearer",
                "expires_in", t.expiresIn(), "refresh_token", t.refreshToken(), "scope", SCOPE));
    }

    @ExceptionHandler(OAuthError.class)
    ResponseEntity<Map<String, String>> refused(OAuthError ex) {
        return ResponseEntity.status("invalid_client".equals(ex.code) ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_REQUEST)
                .cacheControl(CacheControl.noStore()).body(Map.of("error", ex.code, "error_description", ex.getMessage()));
    }
}
