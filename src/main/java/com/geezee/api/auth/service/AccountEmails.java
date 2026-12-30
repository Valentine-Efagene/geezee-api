package com.geezee.api.auth.service;

import com.geezee.api.auth.repository.AccountSecurityRepository;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.users.domain.User;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Tells people what happened to their account. Sent once the change is saved. */
@Component
public class AccountEmails {
    /** {@code id} is a random value the browser keeps; null from older pages. */
    public record Device(String id, String userAgent) {}
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a", Locale.ENGLISH);

    private final AccountSecurityRepository repository;
    private final TransactionalEmailService email;
    private final GeezeeProperties config;

    public AccountEmails(AccountSecurityRepository repository, TransactionalEmailService email, GeezeeProperties config) {
        this.repository = repository; this.email = email; this.config = config;
    }

    /** Remembers the browser and, when it is a new one on an existing account, says so by email. */
    public void signedIn(User user, Device device, boolean newAccount) {
        boolean known = device.id() != null && !repository.seeDevice(user.id(), SecondFactorService.hash(device.id()));
        if (known || newAccount) return;
        send("new_sign_in", user.email(), user, Map.of(
                "device", describe(device.userAgent()),
                "when", ZonedDateTime.now(ZoneId.of("Africa/Lagos")).format(WHEN) + " (Lagos)",
                "securityUrl", config.storeUrl() + "/settings/security",
                "resetUrl", config.storeUrl() + "/forgot-password"));
    }

    public void changed(String to, User user, String headline, String detail) {
        send("account_change", to, user, Map.of("headline", headline, "detail", detail, "supportEmail", config.email().support()));
    }

    public void send(String template, String to, User user, Map<String, String> values) {
        var all = new LinkedHashMap<>(values);
        all.put("greeting", user.name() == null ? "Hello," : "Hello " + user.name() + ",");
        Runnable send = () -> email.sendTemplateSafe(template, to, all);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { send.run(); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { send.run(); }
        });
    }

    /** "Chrome on Windows". The order matters: most browsers also name the ones they copy. */
    static String describe(String agent) {
        if (agent == null) return "A browser we could not name";
        var browser = agent.contains("Edg") ? "Edge" : agent.contains("OPR/") ? "Opera" : agent.contains("SamsungBrowser") ? "Samsung Internet"
                : agent.contains("Firefox/") || agent.contains("FxiOS") ? "Firefox" : agent.contains("Chrome/") || agent.contains("CriOS") ? "Chrome"
                : agent.contains("Safari/") ? "Safari" : "A browser";
        var system = agent.contains("iPhone") ? "iPhone" : agent.contains("iPad") ? "iPad" : agent.contains("Android") ? "Android"
                : agent.contains("Windows") ? "Windows" : agent.contains("Mac OS X") ? "Mac" : agent.contains("Linux") ? "Linux" : null;
        return system == null ? browser : browser + " on " + system;
    }
}
