package com.geezee.api.admin.templates.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.web.PatchField;
import java.util.Map;
import static com.geezee.api.web.RequestFields.stringMap;

public record TemplatePreviewRequest(PatchField<JsonNode> variables) {

    public Map<String,String> overrides() {
        return variables == null ? Map.of() : stringMap(variables.value(), "variables");
    }
}
