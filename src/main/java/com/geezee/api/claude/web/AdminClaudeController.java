package com.geezee.api.claude.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.claude.domain.ClaudeRows.Settings;
import com.geezee.api.claude.service.ClaudeConnections;
import com.geezee.api.web.ApiTime;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/admin/claude")
class AdminClaudeController {
    private final ClaudeConnections connections;
    AdminClaudeController(ClaudeConnections connections) { this.connections = connections; }

    record View(boolean enabled, boolean shareContacts, String connectorUrl, List<Connected> connections) {}
    record Connected(String id, String clientName, String connectedAt, String lastUsedAt, String expiresAt) {}
    record Change(@NotNull Boolean enabled, @NotNull Boolean shareContacts) {}
    record Waiting(String clientName, boolean shareContacts) {}
    record Decision(@NotNull Boolean approve) {}
    record Decided(String redirectUrl) {}

    @GetMapping View get() {
        var s = connections.settings();
        return new View(s.enabled(), s.shareContacts(), connections.mcpUrl(), connections.connected().stream().map(c -> new Connected(c.id(),
                c.clientName(), ApiTime.iso(c.createdAt()), ApiTime.iso(c.lastUsedAt()), ApiTime.iso(c.expiresAt()))).toList());
    }

    @PutMapping View change(@Valid @RequestBody Change body, @AuthenticationPrincipal SessionUser user) {
        connections.save(new Settings(body.enabled(), body.shareContacts()), user.id());
        return get();
    }

    @DeleteMapping("/connections/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnect(@PathVariable String id, @AuthenticationPrincipal SessionUser user) { connections.disconnect(id, user.id()); }

    @GetMapping("/requests/{id}") Waiting request(@PathVariable String id) {
        connections.requireOn();
        return new Waiting(connections.clientName(id), connections.settings().shareContacts());
    }

    /** The browser goes to the address this returns, which finishes signing in. */
    @PostMapping("/requests/{id}/decision")
    Decided decide(@PathVariable String id, @Valid @RequestBody Decision body, @AuthenticationPrincipal SessionUser user) {
        connections.requireOn();
        return new Decided(connections.decide(id, body.approve(), user.id()));
    }
}
