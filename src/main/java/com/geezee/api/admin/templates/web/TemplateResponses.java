package com.geezee.api.admin.templates.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

public final class TemplateResponses {
    private TemplateResponses() {}

    public record EmailTemplate(String code, String name, String description, String kind, String layoutCode, String subject, String textBody, String htmlBody, JsonNode sampleVariables, boolean isSystem, String updatedAt) {}

    public record DocumentTemplate(String code, String name, String description, String htmlTemplate, String cssStyles, JsonNode sampleVariables, boolean isSystem, String updatedAt) {}

    public record EmailListItem(String code, String name, String description, String kind) {}

    public record DocumentListItem(String code, String name, String description) {}

    public record EmailPreview(String html, String text, @JsonInclude(JsonInclude.Include.NON_NULL) String subject) {}

    public record DocumentPreview(String html) {}
}
