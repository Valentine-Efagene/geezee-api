package com.geezee.api.config;

import java.util.LinkedHashMap;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/** Maps Nest-style {@code DATABASE_URL} (postgresql://) to Spring {@code jdbc:postgresql://}. */
public class DatabaseUrlEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (trim(environment.getProperty("SPRING_DATASOURCE_URL")) != null) {
            return;
        }
        var raw = trim(environment.getProperty("DATABASE_URL"));
        if (raw == null) {
            return;
        }
        var map = new LinkedHashMap<String, Object>();
        if (raw.startsWith("postgres://") || raw.startsWith("postgresql://")) {
            var uri = URI.create(raw);
            var credentials = uri.getRawUserInfo();
            if (credentials != null) {
                var separator = credentials.indexOf(':');
                map.put("spring.datasource.username", decode(separator < 0 ? credentials : credentials.substring(0, separator)));
                if (separator >= 0) map.put("spring.datasource.password", decode(credentials.substring(separator + 1)));
                raw = "postgresql://" + uri.getRawAuthority().substring(credentials.length() + 1) + uri.getRawPath()
                        + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            }
        }
        map.put("spring.datasource.url", toJdbc(raw));
        environment.getPropertySources().addFirst(new MapPropertySource("databaseUrl", map));
    }

    static String toJdbc(String url) {
        if (url.startsWith("jdbc:")) {
            return url;
        }
        if (url.startsWith("postgres://")) {
            return "jdbc:postgresql://" + url.substring("postgres://".length());
        }
        if (url.startsWith("postgresql://")) {
            return "jdbc:" + url;
        }
        return url;
    }

    private static String decode(String value) { return URLDecoder.decode(value.replace("+","%2B"), StandardCharsets.UTF_8); }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        var t = value.trim();
        return t.isEmpty() ? null : t;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}