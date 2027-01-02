package com.geezee.api.claude.tools;

import tools.jackson.databind.JsonNode;
import com.geezee.api.claude.tools.Tool.Param;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What Claude sent to a tool, already checked against what the tool takes. */
public final class Args {
    static final int MAX_PAGE = 50, MAX_TEXT = 200;
    private final Map<String, Object> values = new HashMap<>();

    /** The message goes to Claude, so it says what to change. */
    public static class Refused extends RuntimeException { public Refused(String message) { super(message); } }

    Args(List<Param> params, JsonNode given) {
        if (given != null && !given.isMissingNode() && !given.isNull() && !given.isObject()) throw new Refused("arguments must be an object");
        if (given != null) given.propertyNames().forEach(name -> {
            if (params.stream().noneMatch(p -> p.name().equals(name))) throw new Refused("There is no " + name + " here");
        });
        for (var p : params) {
            var value = given == null ? null : given.get(p.name());
            if (value == null || value.isNull() || value.isString() && value.stringValue(null).isBlank()) {
                if (p.required()) throw new Refused(p.name() + " is needed");
                continue;
            }
            values.put(p.name(), read(p, value));
        }
        if (day("from") != null && day("to") != null && day("to").isBefore(day("from"))) throw new Refused("to is before from");
    }

    private static Object read(Param p, JsonNode v) {
        switch (p.type()) {
            case "integer" -> {
                if (!v.isIntegralNumber() || !v.canConvertToInt() || v.intValue() < p.min() || v.intValue() > p.max())
                    throw new Refused(p.name() + " must be a whole number from " + p.min() + " to " + p.max());
                return v.intValue();
            }
            case "boolean" -> {
                if (!v.isBoolean()) throw new Refused(p.name() + " must be true or false");
                return v.booleanValue();
            }
            default -> {
                if (!v.isString() || v.stringValue(null).length() > MAX_TEXT || v.stringValue(null).indexOf('\0') >= 0)
                    throw new Refused(p.name() + " must be text of up to " + MAX_TEXT + " characters");
                var text = v.stringValue(null).trim();
                if (!p.values().isEmpty() && !p.values().contains(text)) throw new Refused(p.name() + " must be one of: " + String.join(", ", p.values()));
                if (!"date".equals(p.format())) return text;
                try { return LocalDate.parse(text); } catch (DateTimeParseException ex) { throw new Refused(p.name() + " must be a day, such as 2026-12-31"); }
            }
        }
    }

    public String text(String name) { return (String) values.get(name); }
    public String text(String name, String otherwise) { return (String) values.getOrDefault(name, otherwise); }
    public Boolean flag(String name) { return (Boolean) values.get(name); }
    public boolean on(String name) { return Boolean.TRUE.equals(values.get(name)); }
    public Integer number(String name) { return (Integer) values.get(name); }
    public LocalDate day(String name) { return (LocalDate) values.get(name); }
    int page() { return (int) values.getOrDefault("page", 1); }
    int limit() { return (int) values.getOrDefault("limit", 20); }
}
