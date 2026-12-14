package com.geezee.api.admin.templates.domain;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.Map;

public final class TemplateRows {
    private TemplateRows() {}

    public record Email(String code, String name, String description, String kind, String layoutCode, String subject, String textBody, String htmlBody, JsonNode sampleVariables, boolean isSystem, Instant updatedAt) {}

    public record Document(String code, String name, String description, String htmlTemplate, String cssStyles, JsonNode sampleVariables, boolean isSystem, Instant updatedAt) {}

    public record EmailSummary(String code, String name, String description, String kind) {}

    public record DocumentSummary(String code, String name, String description) {}

    public record EmailEdit(String name, String description, String subject, String textBody, String htmlBody, Map<String,String> sampleVariables) {}

    public record DocumentEdit(String name, String description, String htmlTemplate, String cssStyles, Map<String,String> sampleVariables) {}
}
