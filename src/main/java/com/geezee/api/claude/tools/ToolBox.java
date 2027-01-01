package com.geezee.api.claude.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geezee.api.persistence.JdbcSupport;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Every tool, and the only way to run one: in a database transaction that Postgres itself refuses to write in. */
@Component
public class ToolBox {
    private static final Logger LOG = LoggerFactory.getLogger(ToolBox.class);
    /** API Gateway gives up after 30 seconds, so stop well before. */
    private static final String LIMITS = "set transaction isolation level repeatable read, read only; set local statement_timeout='12s'";

    /** {@code outcome} is ok, refused or failed. */
    public record Answer(String text, String outcome) { public boolean error() { return !"ok".equals(outcome); } }

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final TransactionTemplate readOnly;
    private final JdbcTemplate db;
    private final JdbcSupport jdbc;
    private final ObjectMapper json;
    private final Presenter presenter;

    ToolBox(List<ToolSet> sets, PlatformTransactionManager transactions, JdbcTemplate db, JdbcSupport jdbc, ObjectMapper json) {
        for (var set : sets) for (var tool : set.tools()) if (tools.put(tool.name(), tool) != null) throw new IllegalStateException("Two tools named " + tool.name());
        readOnly = new TransactionTemplate(transactions);
        readOnly.setReadOnly(true);
        this.db = db; this.jdbc = jdbc; this.json = json;
        presenter = new Presenter(json);
    }

    public boolean has(String name) { return tools.containsKey(name); }

    /** As MCP lists them. */
    public List<Map<String, Object>> list() {
        return tools.values().stream().map(t -> Map.<String, Object>of("name", t.name(), "title", t.title(), "description", t.description(), "inputSchema", schema(t),
                "annotations", Map.of("title", t.title(), "readOnlyHint", true, "destructiveHint", false, "idempotentHint", true, "openWorldHint", false))).toList();
    }

    private static Map<String, Object> schema(Tool t) {
        var properties = new LinkedHashMap<String, Object>();
        var required = new ArrayList<String>();
        for (var p : t.params()) {
            var property = new LinkedHashMap<String, Object>();
            property.put("type", p.type());
            property.put("description", p.description());
            if (!p.values().isEmpty()) property.put("enum", p.values());
            if (p.format() != null) property.put("format", p.format());
            if (p.min() != null) { property.put("minimum", p.min()); property.put("maximum", p.max()); }
            properties.put(p.name(), property);
            if (p.required()) required.add(p.name());
        }
        return Map.of("type", "object", "properties", properties, "required", required, "additionalProperties", false);
    }

    public Answer run(String name, JsonNode arguments, boolean shareContacts) {
        var tool = tools.get(name);
        try {
            var args = new Args(tool.params(), arguments);
            var found = readOnly.execute(s -> {
                db.execute(LIMITS);
                return presenter.show(tool.lookup().read(new Shop(jdbc, shareContacts), args));
            });
            return new Answer(json.writeValueAsString(found), "ok");
        } catch (Args.Refused ex) {
            return new Answer(ex.getMessage(), "refused");
        } catch (Exception ex) {
            LOG.error("Claude tool {} failed", name, ex);
            return new Answer("The shop could not answer. Try again shortly, or ask for less at once.", "failed");
        }
    }
}
