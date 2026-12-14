package com.geezee.api.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

@Component
public class JdbcSupport {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public JdbcSupport(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public <T> List<T> rows(String sql, RowMapper<T> mapper, Object... args) {
        return jdbc.query(sql, mapper, args);
    }

    public <T> T one(String sql, RowMapper<T> mapper, Object... args) {
        var rows = rows(sql, mapper, args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public <T> T scalar(String sql, Class<T> type, Object... args) {
        return one(sql, (rs, row) -> rs.getObject(1, type), args);
    }

    public int update(String sql, Object... args) {
        return jdbc.update(sql, args);
    }

    public void lock(String sql, Object... args) {
        jdbc.query(sql, rs -> null, args);
    }

    public static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    public JsonNode readJson(ResultSet row, String column) throws SQLException {
        String value = row.getString(column);
        if (value == null) return null;
        try {
            return json.readTree(value);
        } catch (JsonProcessingException e) {
            return json.getNodeFactory().textNode(value);
        }
    }

    public String writeJson(Object value) {
        if (value == null) return null;
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
