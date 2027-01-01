package com.geezee.api.config;

import java.time.Duration;
import java.util.Arrays;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@ConfigurationProperties("geezee")
public record GeezeeProperties(String stage, Auth auth, Paystack paystack, String storefrontUrl,
                               String awsRegion, Email email, Cors cors, Media media, String apiUrl) {
    public record Auth(String secret, Duration accessTtl, boolean requireEmailVerification,
                       boolean logEmailCodes, String adminEmails, int scryptLogN,
                       boolean requireAdminSecondFactor, String googleClientId, String googleKeysUrl,
                       String pwnedPasswordsUrl) {}
    public record Paystack(String secret, String apiUrl, String callbackBaseUrl,
                           String webhookSigningSecret) {}
    public record Email(boolean enabled, String from, String replyTo, String logoUrl, String support) {}
    public record Cors(String origins) {}
    public record Media(String bucket, String cdnBaseUrl) {}

    public String storeUrl() {
        if (storefrontUrl != null && !storefrontUrl.isBlank()) return stripSlash(storefrontUrl.trim());
        var origins = Arrays.stream(cors.origins().split(",")).map(String::trim)
                .filter(s -> !s.isEmpty()).toList();
        return stripSlash(origins.stream()
                .filter(s -> !s.matches("(?i)https?://(localhost|127\\.0\\.0\\.1)(:\\d+)?"))
                .findFirst().orElse(origins.isEmpty() ? "http://localhost:3000" : origins.get(0)));
    }

    /** This API's own address, as Claude reaches it. */
    public String publicApiUrl() { return stripSlash(apiUrl.trim()); }

    private static String stripSlash(String value) { return value.replaceFirst("/$", ""); }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(GeezeeProperties.class)
    static class Registration {}
}
