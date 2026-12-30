package com.geezee.api.notifications.service;

import com.geezee.api.admin.templates.service.TemplateService;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.settings.service.ShopSettingsService;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.*;

@Service
public class TransactionalEmailService {
    private final GeezeeProperties config;
    private final TemplateService templates;
    private final ShopSettingsService settings;
    private SesV2Client client;
    public TransactionalEmailService(GeezeeProperties config, TemplateService templates, ShopSettingsService settings) {
        this.config = config; this.templates = templates; this.settings = settings;
    }

    public void sendTemplateSafe(String code, String to, Map<String,String> variables) {
        deliver(code,to,variables);
    }

    public boolean deliver(String code, String to, Map<String,String> variables) { return deliver(code, to, variables, List.of()); }

    /** {@code needed} names variables the customer must get: one the owner's wording leaves out is added at the end. */
    public boolean deliver(String code, String to, Map<String,String> variables, List<String> needed) {
        if (!config.email().enabled()) return false;
        try {
            var rendered = templates.renderEmail(code, variables, needed);
            String subject = rendered.subject(), html = rendered.html();
            if (subject == null || html == null || html.isEmpty()) return false;
            var request = SendEmailRequest.builder().fromEmailAddress(config.email().from())
                    .destination(Destination.builder().toAddresses(to).build())
                    .content(EmailContent.builder().simple(Message.builder().subject(content(subject))
                            .body(Body.builder().text(content(rendered.text())).html(content(html)).build())
                            .build()).build());
            String replyTo = replyTo();
            if (replyTo != null) request.replyToAddresses(replyTo);
            client().sendEmail(request.build());
            return true;
        } catch (RuntimeException ex) {
            LoggerFactory.getLogger(TransactionalEmailService.class).warn("Template email failed: {}", code, ex);
            return false;
        }
    }

    private String replyTo() {
        String contact = settings.getStoreContact().contactEmail();
        if (contact != null && !contact.isBlank()) return contact.trim();
        if (config.email().replyTo() != null && !config.email().replyTo().isBlank()) return config.email().replyTo().trim();
        if (config.email().support() != null && !config.email().support().isBlank()) return config.email().support().trim();
        return null;
    }

    private synchronized SesV2Client client() {
        if (client == null) client = SesV2Client.builder().region(Region.of(config.awsRegion()))
                .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(5))).build();
        return client;
    }
    private static Content content(String s) { return Content.builder().data(s == null ? "" : s).charset("UTF-8").build(); }
    @PreDestroy synchronized void close() { if (client != null) client.close(); }
}
