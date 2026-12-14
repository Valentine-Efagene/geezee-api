package com.geezee.api.admin.templates.web;

import com.geezee.api.admin.templates.service.TemplateService;
import com.geezee.api.admin.templates.web.TemplateResponses.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin")
class TemplateController {
    private final TemplateService service;
    TemplateController(TemplateService service) { this.service = service; }

    @GetMapping("/email-templates") List<EmailListItem> emails() { return service.listEmails(); }
    @GetMapping("/document-templates") List<DocumentListItem> documents() { return service.listDocuments(); }
    @GetMapping("/email-templates/{code}") EmailTemplate email(@PathVariable String code) { return service.email(code); }
    @GetMapping("/document-templates/{code}") DocumentTemplate document(@PathVariable String code) { return service.document(code); }
    @PatchMapping("/email-templates/{code}") EmailTemplate email(@PathVariable String code,
            @Valid @RequestBody EmailTemplatePatch body) { return service.patchEmail(code, body); }
    @PatchMapping("/document-templates/{code}") DocumentTemplate document(@PathVariable String code,
            @Valid @RequestBody DocumentTemplatePatch body) { return service.patchDocument(code, body); }
    @PostMapping("/email-templates/{code}/preview")
    @ResponseStatus(HttpStatus.CREATED)
    EmailPreview emailPreview(@PathVariable String code, @Valid @RequestBody TemplatePreviewRequest body) {
        return service.previewEmail(code, body.overrides());
    }
    @PostMapping("/document-templates/{code}/preview")
    @ResponseStatus(HttpStatus.CREATED)
    DocumentPreview documentPreview(@PathVariable String code, @Valid @RequestBody TemplatePreviewRequest body) {
        return service.previewDocument(code, body.overrides());
    }
}
