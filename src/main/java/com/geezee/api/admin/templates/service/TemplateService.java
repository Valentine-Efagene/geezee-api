package com.geezee.api.admin.templates.service;

import com.geezee.api.admin.templates.domain.TemplateRows.*;
import com.geezee.api.admin.templates.repository.TemplateRepository;
import com.geezee.api.admin.templates.web.DocumentTemplatePatch;
import com.geezee.api.admin.templates.web.EmailTemplatePatch;
import com.geezee.api.admin.templates.web.TemplateResponses.*;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.settings.service.ShopSettingsService;
import com.geezee.api.web.ApiTime;
import com.geezee.api.web.BadRequestException;
import com.geezee.api.web.NotFoundException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import static com.geezee.api.web.RequestFields.stringMap;

@Service
public class TemplateService {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(\\w+)\\}\\}");
    private static final Set<String> RAW = Set.of("contentHtml","contentText","logoUrl","storeUrl","dashboardLink","orderItemsHtml");
    private final TemplateRepository templates;
    private final GeezeeProperties config;
    private final ShopSettingsService settings;

    public TemplateService(TemplateRepository templates, GeezeeProperties config, ShopSettingsService settings) {
        this.templates = templates; this.config = config; this.settings = settings;
    }

    public List<EmailListItem> listEmails() {
        return templates.listEmails().stream().map(t -> new EmailListItem(t.code(), t.name(), t.description(), t.kind())).toList();
    }
    public List<DocumentListItem> listDocuments() {
        return templates.listDocuments().stream().map(t -> new DocumentListItem(t.code(), t.name(), t.description())).toList();
    }
    public EmailTemplate email(String code) { return toResponse(findEmail(code)); }
    public DocumentTemplate document(String code) { return toResponse(findDocument(code)); }

    public EmailTemplate patchEmail(String code, EmailTemplatePatch input) {
        findEmail(code);
        var patch = input.edit();
        if (patch.name() == null && patch.description() == null && patch.subject() == null && patch.textBody() == null
                && patch.htmlBody() == null && patch.sampleVariables() == null) throw new BadRequestException("No fields to update");
        var updated = templates.updateEmail(code, patch);
        if (updated == null) throw new NotFoundException("Template not found");
        return toResponse(updated);
    }

    public DocumentTemplate patchDocument(String code, DocumentTemplatePatch input) {
        findDocument(code);
        var patch = input.edit();
        if (patch.name() == null && patch.description() == null && patch.htmlTemplate() == null && patch.cssStyles() == null
                && patch.sampleVariables() == null) throw new BadRequestException("No fields to update");
        var updated = templates.updateDocument(code, patch);
        if (updated == null) throw new NotFoundException("Template not found");
        return toResponse(updated);
    }

    public DocumentPreview previewDocument(String code, Map<String,String> overrides) {
        return new DocumentPreview(document(code, overrides, true));
    }

    /** For a real document. Like {@link #renderEmail}, it never shows a sample value. */
    public String renderDocument(String code, Map<String,String> variables) { return document(code, variables, false); }

    private String document(String code, Map<String,String> overrides, boolean samples) {
        var row = findDocument(code);
        var vars = new HashMap<String,String>();
        vars.put("brandName", "Geezee");
        if (samples) vars.putAll(stringMap(row.sampleVariables(), "sampleVariables"));
        vars.putAll(overrides);
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1" />
                <style>
                %s
                </style>
                </head>
                <body>
                %s
                </body>
                </html>""".formatted(row.cssStyles() == null ? "" : row.cssStyles().trim(),
                render(row.htmlTemplate(), vars, true));
    }

    public EmailPreview previewEmail(String code, Map<String,String> overrides) { return email(code, overrides, true, List.of()); }

    /** For a real email. A value nobody passed is left out, never filled with the sample one. */
    public EmailPreview renderEmail(String code, Map<String,String> variables, List<String> needed) { return email(code, variables, false, needed); }

    private EmailPreview email(String code, Map<String,String> overrides, boolean samples, List<String> needed) {
        var row = findEmail(code);
        var vars = new HashMap<String,String>();
        vars.put("brandName", "Geezee");
        var store = config.storeUrl();
        vars.put("brandTagline", "Premium hair, made simple");
        vars.put("storeUrl", store);
        vars.put("logoUrl", config.email().logoUrl().isBlank() ? store + "/logo.png" : config.email().logoUrl().trim());
        String contact = settings.getStoreContact().contactEmail();
        vars.put("supportEmail", contact != null ? contact : config.email().support());
        if (samples) vars.putAll(stringMap(row.sampleVariables(), "sampleVariables"));
        vars.putAll(overrides);
        if ("layout".equals(row.kind())) return renderLayout(row, vars, null);
        String layoutCode = row.layoutCode() == null ? "layout_standard" : row.layoutCode();
        var layout = templates.findEmail(layoutCode);
        if (layout == null || !"layout".equals(layout.kind()))
            throw new BadRequestException("Layout \"" + layoutCode + "\" not found");
        String subject = render(row.subject(), vars, false);
        var contentHtml = render(withNeeded(row.htmlBody(), needed, "\n<p style=\"margin:16px 0 0;\">", "</p>"), vars, true);
        var contentText = render(withNeeded(row.textBody(), needed, "\n\n", ""), vars, false);
        vars.put("contentHtml", contentHtml);
        vars.put("contentText", contentText);
        return renderLayout(layout, vars, subject);
    }

    /** Adds what the wording leaves out, after everything the owner wrote. */
    private static String withNeeded(String body, List<String> needed, String open, String close) {
        var out = new StringBuilder(body);
        for (var key : needed) {
            String slot = "{{" + key + "}}";
            if (body.contains(slot)) continue;
            boolean link = key.endsWith("Url");
            out.append(open).append(!link ? slot : close.isEmpty() ? "Track your order: " + slot
                    : "<a href=\"" + slot + "\" style=\"color:#1c1917;\">Track your order</a>").append(close);
        }
        return out.toString();
    }

    private Email findEmail(String code) {
        var template = templates.findEmail(code);
        if (template == null) throw new NotFoundException("Email template not found");
        return template;
    }

    private Document findDocument(String code) {
        var template = templates.findDocument(code);
        if (template == null) throw new NotFoundException("Document template not found");
        return template;
    }

    private static EmailTemplate toResponse(Email r) {
        return new EmailTemplate(r.code(), r.name(), r.description(), r.kind(), r.layoutCode(), r.subject(), r.textBody(),
                r.htmlBody(), r.sampleVariables(), r.isSystem(), ApiTime.iso(r.updatedAt()));
    }

    private static DocumentTemplate toResponse(Document r) {
        return new DocumentTemplate(r.code(), r.name(), r.description(), r.htmlTemplate(), r.cssStyles(), r.sampleVariables(),
                r.isSystem(), ApiTime.iso(r.updatedAt()));
    }

    private static EmailPreview renderLayout(Email layout, Map<String,String> vars, String subject) {
        return new EmailPreview(render(layout.htmlBody(), vars, true), render(layout.textBody(), vars, false), subject);
    }

    static String render(String template, Map<String,String> vars, boolean html) {
        return PLACEHOLDER.matcher(template).replaceAll(m -> {
            String key = m.group(1), value = vars.get(key);
            if (value == null) value = "";
            return Matcher.quoteReplacement(html && !RAW.contains(key) ? escape(value) : value);
        });
    }
    public static String escape(String text) {
        return text.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }
}
