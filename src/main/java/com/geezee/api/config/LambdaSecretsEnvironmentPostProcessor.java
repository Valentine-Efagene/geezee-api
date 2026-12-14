package com.geezee.api.config;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Loads JWT and DATABASE URLs from Secrets Manager when ARNs are set (Lambda deploy).
 * Mirrors Nest {@code ensureLambdaSecrets} before datasource autoconfiguration runs.
 */
public class LambdaSecretsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        var injected = new LinkedHashMap<String, Object>();
        String swagger = environment.getProperty("ENABLE_SWAGGER", "");
        injected.put("geezee.openapi.enabled", "true".equals(swagger)
                || !"false".equals(swagger) && !"prod".equals(environment.getProperty("STAGE", "dev")));

        var jwtArn = trim(environment.getProperty("JWT_SECRET_ARN"));
        if (jwtArn != null && (trim(environment.getProperty("JWT_SECRET")) == null
                || trim(environment.getProperty("JWT_SECRET")).length() < 32)) {
            var secret = SecretLoader.loadJsonSecret(jwtArn).get("secret");
            if (secret == null || secret.length() < 32) {
                throw new IllegalStateException("JWT secret from Secrets Manager is missing or too short");
            }
            injected.put("JWT_SECRET", secret);
        }

        var dbArn = trim(environment.getProperty("DATABASE_SECRET_ARN"));
        if (dbArn != null && trim(environment.getProperty("DATABASE_URL")) == null) {
            injected.put("DATABASE_URL", SecretLoader.databaseUrlFromSecret(dbArn));
        }

        if (!injected.isEmpty()) {
            environment.getPropertySources().addFirst(new MapPropertySource("lambdaSecrets", injected));
        }
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        var t = value.trim();
        return t.isEmpty() ? null : t;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}