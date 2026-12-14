package com.geezee.api.admin.templates.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.admin.templates.domain.TemplateRows.DocumentEdit;
import com.geezee.api.web.PatchField;
import static com.geezee.api.web.RequestFields.*;

public record DocumentTemplatePatch(PatchField<String> name,
        PatchField<String> description,
        PatchField<String> htmlTemplate,
        PatchField<String> cssStyles, PatchField<JsonNode> sampleVariables) {

    public DocumentEdit edit() {
        return new DocumentEdit(
                name == null ? null : required(name.value(), "name", 1, 200),
                description == null ? null : required(description.value(), "description", 0, 2000),
                htmlTemplate == null ? null : required(htmlTemplate.value(), "htmlTemplate", 0, 200000),
                cssStyles == null ? null : required(cssStyles.value(), "cssStyles", 0, 100000),
                sampleVariables == null ? null : stringMap(sampleVariables.value(), "sampleVariables"));
    }
}
