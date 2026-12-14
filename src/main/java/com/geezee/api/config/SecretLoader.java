package com.geezee.api.config;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.secretsmanager.SecretsManagerClient;
import software.amazon.awssdk.services.secretsmanager.model.GetSecretValueRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

final class SecretLoader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SecretLoader() {}

    static Map<String, String> loadJsonSecret(String secretArn) {
        var region = Region.of(System.getenv().getOrDefault("AWS_REGION", "us-east-1"));
        try (var sm = SecretsManagerClient.builder().region(region).build()) {
            var raw = sm.getSecretValue(GetSecretValueRequest.builder().secretId(secretArn).build())
                    .secretString();
            if (raw == null || raw.isBlank()) {
                throw new IllegalStateException("Secret has no SecretString");
            }
            return MAPPER.readValue(raw.trim(), new TypeReference<>() {});
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read secret " + secretArn, e);
        }
    }

    static String databaseUrlFromSecret(String secretArn) {
        var region = Region.of(System.getenv().getOrDefault("AWS_REGION", "us-east-1"));
        try (var sm = SecretsManagerClient.builder().region(region).build()) {
            var raw = sm.getSecretValue(GetSecretValueRequest.builder().secretId(secretArn).build())
                    .secretString();
            if (raw == null || raw.isBlank()) {
                throw new IllegalStateException("Secret has no SecretString");
            }
            var trimmed = raw.trim();
            if (trimmed.startsWith("postgresql://") || trimmed.startsWith("postgres://")) {
                return trimmed;
            }
            Map<String, Object> parsed = MAPPER.readValue(trimmed, new TypeReference<>() {});
            var direct = stringField(parsed, "url");
            if (direct != null) {
                return direct;
            }
            direct = stringField(parsed, "DATABASE_URL");
            if (direct != null) {
                return direct;
            }
            var username = stringField(parsed, "username");
            var password = stringField(parsed, "password");
            var host = stringField(parsed, "host");
            if (username == null || password == null || host == null) {
                throw new IllegalStateException(
                        "Database secret JSON must include url or username/password/host");
            }
            var port = parsed.get("port") instanceof Number n ? n.intValue() : 5432;
            var db = stringField(parsed, "dbname");
            if (db == null) {
                db = "geezee";
            }
            return "postgresql://"
                    + enc(username)
                    + ":"
                    + enc(password)
                    + "@"
                    + host
                    + ":"
                    + port
                    + "/"
                    + db
                    + "?sslmode=require";
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to resolve database URL from " + secretArn, e);
        }
    }

    private static String stringField(Map<String, Object> map, String key) {
        var v = map.get(key);
        if (v == null) {
            return null;
        }
        var s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}