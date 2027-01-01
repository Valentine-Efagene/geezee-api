package com.geezee.api.claude.tools;

import java.util.ArrayList;
import java.util.List;

/** A query put together from fixed text. Anything Claude sent goes in as a value, never as text. */
final class Sql {
    private final StringBuilder text;
    final List<Object> values = new ArrayList<>();

    Sql(String start, Object... values) { text = new StringBuilder(start); this.values.addAll(List.of(values)); }

    /** Skipped when {@code value} is null. A condition that names it more than once gets it each time. */
    Sql and(String condition, Object value) {
        if (value == null) return this;
        text.append(" and (").append(condition).append(')');
        for (long n = condition.chars().filter(c -> c == '?').count(); n > 0; n--) values.add(value);
        return this;
    }
    Sql when(boolean wanted, String condition) { if (wanted) text.append(" and (").append(condition).append(')'); return this; }

    /** Any of these contains what was typed. */
    Sql search(String typed, String... columns) {
        if (typed == null) return this;
        var like = "%" + typed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return and(String.join(" or ", java.util.Arrays.stream(columns).map(c -> c + " ilike ?").toList()), like);
    }

    /** By Nigerian calendar days, both included. */
    Sql between(String moment, Args a) {
        var day = "(" + moment + " at time zone 'Africa/Lagos')::date";
        return and(day + ">=?", a.day("from")).and(day + "<=?", a.day("to"));
    }

    Sql then(String more) { text.append(' ').append(more); return this; }

    @Override public String toString() { return text.toString(); }
}
