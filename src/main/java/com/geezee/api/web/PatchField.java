package com.geezee.api.web;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.BeanProperty;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.deser.ContextualDeserializer;
import java.io.IOException;
import java.util.List;

/** A null wrapper is omitted; a wrapper with a null value was explicitly set to null. */
@JsonDeserialize(using = PatchField.Deserializer.class)
public record PatchField<T>(T value) {
    public static final class Deserializer extends JsonDeserializer<PatchField<?>> implements ContextualDeserializer {
        private final JavaType type;

        public Deserializer() { this(null); }
        private Deserializer(JavaType type) { this.type = type; }

        @Override public JsonDeserializer<?> createContextual(DeserializationContext context, BeanProperty property) {
            return new Deserializer(context.getContextualType().containedType(0));
        }

        @Override public PatchField<?> deserialize(JsonParser p, DeserializationContext context) throws IOException {
            var node = p.<JsonNode>readValueAsTree();
            Class<?> raw = type.getRawClass();
            boolean valid = raw == String.class ? node.isTextual()
                    : raw == Integer.class ? RequestFields.isInteger(node)
                    : raw == Double.class ? RequestFields.isFinite(node)
                    : raw == Boolean.class ? node.isBoolean()
                    : raw == List.class ? node.isArray()
                    : true;
            if (valid && raw == List.class && type.containedType(0).hasRawClass(String.class)) {
                for (var item : node) if (!item.isTextual())
                    return context.reportInputMismatch(type, "Expected only strings in the list");
            }
            if (!valid) return context.reportInputMismatch(type, "Unexpected JSON type");
            return new PatchField<>(context.readTreeAsValue(node, type));
        }

        @Override public PatchField<?> getNullValue(DeserializationContext context) { return new PatchField<>(null); }
        @Override public PatchField<?> getAbsentValue(DeserializationContext context) { return null; }
    }
}
