package com.geezee.api.admin.templates.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.geezee.api.admin.templates.repository.TemplateRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class TemplateBootstrap implements ApplicationRunner {
    private final TemplateRepository templates;
    private final ObjectMapper json;
    TemplateBootstrap(TemplateRepository templates, ObjectMapper json) { this.templates = templates; this.json = json; }

    @Override public void run(ApplicationArguments args) {
        try (var input = new ClassPathResource("template-defaults.json").getInputStream()) {
            var defs = json.readTree(input);
            for (var t : defs.get("email")) templates.seedEmail(value(t,"code"),value(t,"name"),value(t,"description"),value(t,"kind"),value(t,"layoutCode"),
                    value(t,"subject"),value(t,"textBody"),value(t,"htmlBody"),t.get("sampleVariables").toString());
            for (var t : defs.get("email")) templates.addEmailSamples(value(t,"code"), t.get("sampleVariables").toString());
            for (var t : defs.get("document")) templates.seedDocument(value(t,"code"),value(t,"name"),value(t,"description"),value(t,"htmlTemplate"),
                    value(t,"cssStyles"),t.get("sampleVariables").toString());
        } catch (Exception ex) {
            LoggerFactory.getLogger(TemplateBootstrap.class).warn("Unable to seed template defaults",ex);
        }
    }

    private static String value(JsonNode row, String k) { return row.path(k).isNull() ? null : row.path(k).asText(); }
}
