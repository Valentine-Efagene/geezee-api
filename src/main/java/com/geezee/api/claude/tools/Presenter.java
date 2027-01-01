package com.geezee.api.claude.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Gives Claude naira, percent and Nigerian time, so it never has to convert anything itself. */
final class Presenter {
    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");
    /** How times come out of the dashboard's own records. */
    private static final Pattern UTC = Pattern.compile("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d+)?Z");
    private final ObjectMapper json;

    Presenter(ObjectMapper json) { this.json = json; }

    JsonNode show(Object value) {
        if (value instanceof Map<?, ?> map) {
            var out = json.createObjectNode();
            map.forEach((k, v) -> out.set(k.toString(), show(v)));
            return units(out);
        }
        if (value instanceof List<?> list) {
            var out = json.createArrayNode();
            list.forEach(v -> out.add(show(v)));
            return out;
        }
        if (value instanceof Instant i) return json.getNodeFactory().textNode(TIME.format(i.atZone(LAGOS)));
        return units(json.valueToTree(value));
    }

    private JsonNode units(JsonNode node) {
        if (node instanceof ArrayNode array) {
            var out = json.createArrayNode();
            array.forEach(v -> out.add(units(v)));
            return out;
        }
        if (node.isTextual() && UTC.matcher(node.textValue()).matches()) return show(Instant.parse(node.textValue()));
        if (!(node instanceof ObjectNode object)) return node;
        var out = json.createObjectNode();
        object.fields().forEachRemaining(f -> {
            if (f.getKey().endsWith("Kobo")) out.set(renamed(f.getKey(), "Kobo", "Naira"), hundredth(f.getValue()));
            else if (f.getKey().endsWith("Bps")) out.set(renamed(f.getKey(), "Bps", "Percent").replace("percentPercent", "percent"), hundredth(f.getValue()));
            else out.set(f.getKey(), units(f.getValue()));
        });
        return out;
    }

    private static String renamed(String name, String unit, String to) { return name.substring(0, name.length() - unit.length()) + to; }

    private JsonNode hundredth(JsonNode value) {
        if (!value.isNumber()) return value;
        var amount = value.decimalValue().movePointLeft(2).stripTrailingZeros();
        return json.getNodeFactory().numberNode(amount.scale() < 0 ? amount.setScale(0) : amount);
    }
}
