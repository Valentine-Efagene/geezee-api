package com.geezee.api.auth.service;

import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.web.ApiStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.Duration;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Turns away passwords known from data leaks, asking the Have I Been Pwned range API. It is only sent the first five
 * characters of a hash, which hundreds of passwords share, and the answer is compared here. If it does not answer in
 * time, the password is accepted: a slow outside service must not stop people signing up or getting back in.
 */
@Component
public class BreachedPasswords {
    private static final Logger LOG = LoggerFactory.getLogger(BreachedPasswords.class);
    private static final int PREFIX = 5;
    private final RestClient http;

    public BreachedPasswords(GeezeeProperties config) {
        String url = config.auth().pwnedPasswordsUrl();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(Duration.ofSeconds(2));
        http = url == null || url.isBlank() ? null : RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeader("User-Agent", "password-check")
                // Pads the answer, so its size does not hint at which hashes were asked for.
                .defaultHeader("Add-Padding", "true").build();
    }

    /** Only for a password being set. One already in use is never checked again. */
    public void requireUnknown(String password) {
        if (http != null && known(password)) throw new ApiStatusException(HttpStatus.BAD_REQUEST,
                "This password is known from a data leak. Choose a different one.", "PASSWORD_BREACHED");
    }

    private boolean known(String password) {
        String hash = sha1(password);
        try {
            String answer = http.get().uri("/range/{prefix}", hash.substring(0, PREFIX)).retrieve().body(String.class);
            // Each line is the rest of a hash and how often it was seen. Padding was seen 0 times.
            return answer != null && answer.lines().map(String::trim)
                    .anyMatch(line -> line.startsWith(hash.substring(PREFIX) + ":") && !line.endsWith(":0"));
        } catch (RestClientException ex) {
            LOG.warn("Could not check a new password against known leaks, so it was accepted: {}", ex.getClass().getSimpleName());
            return false;
        }
    }

    /** Of the same form of the password that is stored. */
    private static String sha1(String password) {
        try {
            return HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-1")
                    .digest(Normalizer.normalize(password, Normalizer.Form.NFKC).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
