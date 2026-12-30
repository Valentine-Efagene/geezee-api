package com.geezee.api.auth.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.web.ApiStatusException;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** Checks the ID token that Google's button gives the browser. */
@Component
public class GoogleSignIn {
    /** {@code ownsAddress}: Google itself runs this mailbox, so whoever holds the token holds the address. */
    public record Identity(String subject, String email, String name, boolean ownsAddress) {}

    private final String clientId;
    private final JwtDecoder decoder;

    public GoogleSignIn(GeezeeProperties config) {
        clientId = config.auth().googleClientId();
        if (clientId == null || clientId.isBlank()) { decoder = null; return; }
        var google = NimbusJwtDecoder.withJwkSetUri(config.auth().googleKeysUrl()).build();
        google.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(),
                new JwtClaimValidator<Object>("iss", iss -> iss != null
                        && List.of("https://accounts.google.com", "accounts.google.com").contains(iss.toString())),
                new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(clientId))));
        decoder = google;
    }

    public Identity verify(String credential) {
        if (decoder == null) throw new ApiStatusException(HttpStatus.NOT_FOUND, "Google sign-in is not available");
        try {
            var token = decoder.decode(credential);
            var email = token.getClaimAsString("email");
            if (token.getSubject() == null || email == null || !Boolean.TRUE.equals(token.getClaimAsBoolean("email_verified"))) throw refused();
            email = email.toLowerCase(Locale.ROOT);
            return new Identity(token.getSubject(), email, token.getClaimAsString("name"),
                    email.endsWith("@gmail.com") || token.getClaimAsString("hd") != null);
        } catch (JwtException ex) { throw refused(); }
    }

    private static ApiStatusException refused() {
        return new ApiStatusException(HttpStatus.UNAUTHORIZED, "Google sign-in did not work. Try again.");
    }
}
