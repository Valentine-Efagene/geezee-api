package com.geezee.api.claude.tools;

import java.util.ArrayList;
import java.util.List;

/** Something Claude can look up. {@code lookup} only gets a {@link Shop}, which can read and nothing else. */
public record Tool(String name, String title, String description, List<Param> params, Lookup lookup) {
    public interface Lookup { Object read(Shop shop, Args args); }

    /** {@code type} is string, integer or boolean. {@code format} is null or date. */
    public record Param(String name, String type, String description, List<String> values, String format, boolean required, Integer min, Integer max) {}

    public static Param text(String name, String description) { return new Param(name, "string", description, List.of(), null, false, null, null); }
    public static Param needed(String name, String description) { return new Param(name, "string", description, List.of(), null, true, null, null); }
    public static Param choice(String name, String description, String... values) {
        return new Param(name, "string", description, List.of(values), null, false, null, null);
    }
    public static Param flag(String name, String description) { return new Param(name, "boolean", description, List.of(), null, false, null, null); }
    public static Param number(String name, String description, int min, int max) {
        return new Param(name, "integer", description, List.of(), null, false, min, max);
    }
    private static Param day(String name, String description) {
        return new Param(name, "string", description + ", YYYY-MM-DD, Nigerian time", List.of(), "date", false, null, null);
    }

    /** Adds {@code from} and {@code to}. */
    public static List<Param> dated(Param... params) {
        var all = new ArrayList<>(List.of(params));
        all.add(day("from", "First day"));
        all.add(day("to", "Last day, included"));
        return all;
    }

    /** Adds {@code page} and {@code limit}. */
    public static List<Param> paged(List<Param> params) {
        var all = new ArrayList<>(params);
        all.add(number("page", "Page number, starting at 1", 1, 10_000));
        all.add(number("limit", "Results per page, 20 if left out", 1, Args.MAX_PAGE));
        return all;
    }
    public static List<Param> paged(Param... params) { return paged(List.of(params)); }
}
