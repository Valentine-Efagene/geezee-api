package com.geezee.api.e2e.support;

import java.lang.annotation.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * One API journey: a folder holding the test and the {@code report.md} it rewrites on every run.
 * Steps are the {@code @Test} methods, in {@code @Order}, titled by {@code @DisplayName}.
 * Skipped unless {@code RUN_E2E=1}, so plain {@code mvn test} never needs a database.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@EnabledIfEnvironmentVariable(named = "RUN_E2E", matches = "1")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@ExtendWith(JourneyReport.class)
public @interface ApiJourney {
    String title();
    String purpose();
}
