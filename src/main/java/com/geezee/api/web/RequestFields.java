package com.geezee.api.web;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/** Keep Jackson's scalar coercion from changing the types accepted by the HTTP API. */
public final class RequestFields {
    public static final String EMAIL = "[^\\s@]+@[^\\s@]+\\.[^\\s@]+";

    private RequestFields() {}

    @Target({FIELD, METHOD, PARAMETER, RECORD_COMPONENT})
    @Retention(RUNTIME)
    @JacksonAnnotationsInside
    @JsonDeserialize(using = TextDeserializer.class)
    public @interface Text {}

    @Target({FIELD, METHOD, PARAMETER, RECORD_COMPONENT})
    @Retention(RUNTIME)
    @JacksonAnnotationsInside
    @JsonDeserialize(using = IntegerDeserializer.class)
    public @interface Int {}

    public static final class TextDeserializer extends ValueDeserializer<String> {
        @Override public String deserialize(JsonParser p, DeserializationContext context) {
            var node = p.<JsonNode>readValueAsTree();
            if (!node.isString()) return context.reportInputMismatch(String.class, "Expected a string");
            return node.stringValue(null);
        }
    }

    public static final class IntegerDeserializer extends ValueDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser p, DeserializationContext context) {
            var node = p.<JsonNode>readValueAsTree();
            if (!isInteger(node)) return context.reportInputMismatch(Integer.class, "Expected an integer");
            return node.intValue();
        }
    }

    static boolean isInteger(JsonNode node) {
        double value = node.doubleValue(Double.NaN);
        return node.isNumber() && value == (int) value;
    }

    static boolean isFinite(JsonNode node) {
        return node.isNumber() && Double.isFinite(node.doubleValue(Double.NaN));
    }

    public static String required(String value, String field, int min, int max) {
        if (value == null || value.length() < min || value.length() > max)
            throw new BadRequestException("Invalid " + field);
        return value;
    }

    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static Map<String,String> stringMap(JsonNode value, String field) {
        if (value == null || !value.isObject()) throw new BadRequestException("Invalid " + field);
        var result = new LinkedHashMap<String,String>();
        value.properties().forEach(entry -> {
            if (!entry.getValue().isString()) throw new BadRequestException("Invalid " + field);
            result.put(entry.getKey(), entry.getValue().stringValue(null));
        });
        return result;
    }

    public static List<String> stringList(List<String> value, String field, boolean nonempty) {
        if (value == null || nonempty && value.isEmpty() || value.stream().anyMatch(s -> s == null || s.isEmpty()))
            throw new BadRequestException("Invalid " + field);
        return value;
    }
}
