package com.geezee.api.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUrlEnvironmentPostProcessorTest {
    @Test
    void splitsNestUrlWithoutLosingEscapedCredentials() {
        var env = new MockEnvironment().withProperty("DATABASE_URL",
                "postgresql://db%40user:p%3A%40%20+@127.0.0.1:5432/geezee?sslmode=require");
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(env,null);
        assertEquals("jdbc:postgresql://127.0.0.1:5432/geezee?sslmode=require",env.getProperty("spring.datasource.url"));
        assertEquals("db@user",env.getProperty("spring.datasource.username"));
        assertEquals("p:@ +",env.getProperty("spring.datasource.password"));
    }

    @Test
    void springDatasourceUrlSkipsNestMapping() {
        var env = new MockEnvironment()
                .withProperty("DATABASE_URL","postgresql://other/geezee")
                .withProperty("SPRING_DATASOURCE_URL","jdbc:postgresql://localhost/geezee")
                .withProperty("spring.datasource.url","jdbc:postgresql://localhost/geezee");
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(env,null);
        assertEquals("jdbc:postgresql://localhost/geezee",env.getProperty("spring.datasource.url"));
    }

    @Test
    void databaseUrlOverridesYamlDefault() {
        var env = new MockEnvironment()
                .withProperty("DATABASE_URL","postgresql://geezee:geezee@127.0.0.1:5435/geezee")
                .withProperty("spring.datasource.url","jdbc:postgresql://localhost:5432/geezee");
        new DatabaseUrlEnvironmentPostProcessor().postProcessEnvironment(env,null);
        assertEquals("jdbc:postgresql://127.0.0.1:5435/geezee",env.getProperty("spring.datasource.url"));
    }
}
