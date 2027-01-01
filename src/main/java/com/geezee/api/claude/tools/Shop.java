package com.geezee.api.claude.tools;

import com.geezee.api.persistence.JdbcSupport;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shop's data, for one lookup. Every query names the columns it returns, so a new column stays private until someone
 * adds it. {@link Presenter} turns kobo into naira and times into Nigerian time.
 */
public final class Shop {
    private final JdbcSupport jdbc;
    private final boolean contacts;

    Shop(JdbcSupport jdbc, boolean contacts) { this.jdbc = jdbc; this.contacts = contacts; }

    /** Whether the owner lets Claude see emails, phone numbers and street addresses. */
    boolean contacts() { return contacts; }

    /** More columns for a select list, when contact details are shared. */
    String contacts(String columns) { return contacts ? "," + columns : ""; }

    List<Map<String, Object>> rows(Sql q) { return jdbc.rows(q.toString(), this::row, q.values.toArray()); }
    List<Map<String, Object>> rows(String sql, Object... values) { return jdbc.rows(sql, this::row, values); }
    Map<String, Object> one(String sql, Object... values) { return jdbc.one(sql, this::row, values); }

    /** One page, and how many there are in all. {@code order} ends with something unique, so pages never overlap. */
    Map<String, Object> page(Sql q, String order, Args a) {
        int total = jdbc.scalar("select count(*)::int from (" + q + ") counted", Integer.class, q.values.toArray());
        var page = new LinkedHashMap<String, Object>();
        page.put("total", total);
        page.put("page", a.page());
        page.put("pages", (total + a.limit() - 1) / a.limit());
        page.put("items", rows(q.then("order by " + order + " limit " + a.limit() + " offset " + (long) (a.page() - 1) * a.limit())));
        return page;
    }

    private Map<String, Object> row(ResultSet r, int n) throws SQLException {
        var meta = r.getMetaData();
        var row = new LinkedHashMap<String, Object>();
        for (int i = 1; i <= meta.getColumnCount(); i++) row.put(camel(meta.getColumnLabel(i)), value(r, i));
        return row;
    }

    private Object value(ResultSet r, int i) throws SQLException {
        var type = r.getMetaData().getColumnTypeName(i);
        if (type.startsWith("json")) return jdbc.readJson(r, r.getMetaData().getColumnLabel(i));
        var v = r.getObject(i);
        if (v instanceof Timestamp t) return t.toInstant();
        if (v instanceof Date d) return d.toLocalDate().toString();
        return v == null || v instanceof Number || v instanceof Boolean ? v : r.getString(i);
    }

    private static String camel(String column) {
        var name = new StringBuilder();
        boolean up = false;
        for (char c : column.toCharArray()) {
            if (c == '_') up = true;
            else { name.append(up ? Character.toUpperCase(c) : c); up = false; }
        }
        return name.toString();
    }
}
