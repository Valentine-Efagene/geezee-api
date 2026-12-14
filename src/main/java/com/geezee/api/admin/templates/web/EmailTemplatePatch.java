package com.geezee.api.admin.templates.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.admin.templates.domain.TemplateRows.EmailEdit;
import com.geezee.api.web.PatchField;
import static com.geezee.api.web.RequestFields.*;

public record EmailTemplatePatch(PatchField<String> name,
        PatchField<String> description,
        PatchField<String> subject,
        PatchField<String> textBody,
        PatchField<String> htmlBody, PatchField<JsonNode> sampleVariables) {

    public EmailEdit edit() {
        return new EmailEdit(
                name == null ? null : required(name.value(), "name", 1, 200),
                description == null ? null : required(description.value(), "description", 0, 2000),
                subject == null ? null : required(subject.value(), "subject", 0, 500),
                textBody == null ? null : required(textBody.value(), "textBody", 0, 100000),
                htmlBody == null ? null : required(htmlBody.value(), "htmlBody", 0, 200000),
                sampleVariables == null ? null : stringMap(sampleVariables.value(), "sampleVariables"));
    }
}
