package com.geezee.api.web;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;
import java.util.List;

/** A null wrapper is omitted; a wrapper with a null value was explicitly set to null. */
@JsonDeserialize(using = PatchField.Deserializer.class)
public record PatchField<T>(T value) {
    public static final class Deserializer extends ValueDeserializer<PatchField<?>> {
        private final JavaType type;

        public Deserializer() { this(null); }
        private Deserializer(JavaType type) { this.type = type; }

        @Override public ValueDeserializer<?> createContextual(DeserializationContext context, BeanProperty property) {
            return new Deserializer(context.getContextualType().containedType(0));
        }

        @Override public PatchField<?> deserialize(JsonParser p, DeserializationContext context) {
            var node = p.<JsonNode>readValueAsTree();
            Class<?> raw = type.getRawClass();
            boolean valid = raw == String.class ? node.isString()
                    : raw == Integer.class ? RequestFields.isInteger(node)
                    : raw == Double.class ? RequestFields.isFinite(node)
                    : raw == Boolean.class ? node.isBoolean()
                    : raw == List.class ? node.isArray()
                    : true;
            if (valid && raw == List.class && type.containedType(0).hasRawClass(String.class)) {
                for (var item : node) if (!item.isString())
                    return context.reportInputMismatch(type, "Expected only strings in the list");
            }
            if (!valid) return context.reportInputMismatch(type, "Unexpected JSON type");
            return new PatchField<>(context.readTreeAsValue(node, type));
        }

        @Override public PatchField<?> getNullValue(DeserializationContext context) { return new PatchField<>(null); }
        @Override public PatchField<?> getAbsentValue(DeserializationContext context) { return null; }
    }
}
