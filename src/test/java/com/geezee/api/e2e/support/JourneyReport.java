package com.geezee.api.e2e.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.*;

/** Rewrites the journey folder's {@code report.md} after every run. */
public class JourneyReport implements BeforeAllCallback, BeforeTestExecutionCallback, AfterTestExecutionCallback, AfterAllCallback {
    private static final class Step {
        final String method, title;
        Boolean passed;
        String error;
        Instant started;
        long millis;
        final Set<String> calls = new LinkedHashSet<>();
        Step(String method, String title) { this.method = method; this.title = title; }
    }

    private static Step current;
    private final List<Step> steps = new ArrayList<>();
    private Instant started;

    /** Called by the HTTP client so each step lists the requests it made. */
    static void record(String method, String path, int status) {
        if (current == null) return;
        current.calls.add(method + " " + path.replaceFirst("\\?.*$", "")
                .replaceAll("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}", "{id}").replaceAll("GZ-[0-9A-F]+", "{reference}")
                + " → " + status);
    }

    @Override public void beforeAll(ExtensionContext context) {
        started = Instant.now();
        Arrays.stream(context.getRequiredTestClass().getDeclaredMethods()).filter(m -> m.isAnnotationPresent(Test.class))
                .sorted(Comparator.comparingInt(m -> m.getAnnotation(Order.class).value()))
                .forEach(m -> steps.add(new Step(m.getName(), m.getAnnotation(DisplayName.class).value())));
    }

    @Override public void beforeTestExecution(ExtensionContext context) {
        current = step(context);
        current.started = Instant.now();
    }

    @Override public void afterTestExecution(ExtensionContext context) {
        var step = step(context);
        step.millis = Duration.between(step.started, Instant.now()).toMillis();
        step.passed = context.getExecutionException().isEmpty();
        step.error = context.getExecutionException().map(JourneyReport::summary).orElse(null);
        current = null;
    }

    @Override public void afterAll(ExtensionContext context) {
        var type = context.getRequiredTestClass();
        var folder = Path.of("src/test/java", type.getPackageName().split("\\."));
        try { Files.writeString(folder.resolve("report.md"), render(type)); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    private Step step(ExtensionContext context) {
        var name = context.getRequiredTestMethod().getName();
        return steps.stream().filter(s -> s.method.equals(name)).findFirst().orElseThrow();
    }

    private String render(Class<?> type) {
        var journey = type.getAnnotation(ApiJourney.class);
        long passed = steps.stream().filter(s -> Boolean.TRUE.equals(s.passed)).count();
        var failures = steps.stream().filter(s -> Boolean.FALSE.equals(s.passed)).toList();
        boolean green = passed == steps.size();
        String command = "npm run test:e2e -- " + type.getSimpleName();
        String result = green ? "✅ **PASS** (" + passed + " of " + steps.size() + " steps)"
                : (failures.isEmpty() ? "❌ **INCOMPLETE** — " : "❌ **FAIL** — " + failures.size() + " failed, ")
                + passed + " of " + steps.size() + " passed";
        var out = new StringBuilder();
        out.append("# ").append(journey.title()).append(" — API e2e report\n\n").append(journey.purpose()).append("\n\n")
                .append("_Written by [`").append(type.getSimpleName()).append(".java`](./").append(type.getSimpleName())
                .append(".java) on every run. Do not edit by hand: change the test and re-run._\n\n")
                .append("## Last run status\n\n| Field | Value |\n| ----- | ----- |\n")
                .append("| **Result** | ").append(result).append(" |\n")
                .append("| **Date** | ").append(LocalDate.now()).append(" |\n")
                .append("| **Duration** | ").append(duration(Duration.between(started, Instant.now()).toMillis())).append(" |\n")
                .append("| **Command** | `").append(command).append("` |\n")
                .append("| **Stack** | Spring Boot over HTTP, throwaway Postgres 16, fake Paystack and fake SES |\n\n")
                .append("**Legend:** ✅ passed · ❌ failed · ⏳ not run\n\n");
        out.append("## Journey flow\n\n```mermaid\nflowchart TD\n")
                .append("    classDef pass fill:#d1fae5,stroke:#059669,color:#064e3b\n")
                .append("    classDef fail fill:#fee2e2,stroke:#dc2626,color:#7f1d1d\n")
                .append("    classDef pending fill:#fef3c7,stroke:#d97706,color:#78350f\n\n");
        for (int i = 0; i < steps.size(); i++)
            out.append("    S").append(i + 1).append("[\"").append(mark(steps.get(i))).append(' ').append(i + 1).append(' ')
                    .append(steps.get(i).title.replace("\"", "'").replace("<", "‹").replace(">", "›")).append("\"]:::")
                    .append(steps.get(i).passed == null ? "pending" : steps.get(i).passed ? "pass" : "fail").append('\n');
        out.append("\n    ");
        for (int i = 0; i < steps.size(); i++) out.append(i == 0 ? "" : " --> ").append('S').append(i + 1);
        out.append("\n```\n\n## Per-step checklist\n\n| # | Step | Result | Time | Requests |\n| --- | ---- | ------ | ---- | -------- |\n");
        for (int i = 0; i < steps.size(); i++) {
            var step = steps.get(i);
            out.append("| ").append(i + 1).append(" | ").append(cell(step.title)).append(" | ").append(mark(step)).append(" | ")
                    .append(step.passed == null ? "—" : duration(step.millis)).append(" | ")
                    .append(step.calls.isEmpty() ? "—" : step.calls.stream().map(c -> "`" + c + "`").collect(Collectors.joining("<br/>")))
                    .append(" |\n");
        }
        if (!failures.isEmpty()) {
            out.append("\n## Failures\n\n");
            for (var step : failures)
                out.append("- **").append(steps.indexOf(step) + 1).append(". ").append(step.title).append("** — ")
                        .append(step.error).append('\n');
        }
        return out.toString();
    }

    private static String mark(Step step) { return step.passed == null ? "⏳" : step.passed ? "✅" : "❌"; }
    private static String cell(String text) { return text.replace("|", "\\|"); }
    private static String duration(long millis) {
        return millis < 1000 ? millis + " ms" : String.format(Locale.ROOT, "%.1f s", millis / 1000.0);
    }
    private static String summary(Throwable error) {
        var text = String.valueOf(error.getMessage()).lines().map(String::trim).filter(l -> !l.isEmpty()).limit(4)
                .collect(Collectors.joining(" "));
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }
}
