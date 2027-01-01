package com.geezee.api.claude.domain;

import java.time.Instant;

public final class ClaudeRows {
    private ClaudeRows() {}

    /** {@code shareContacts} lets Claude read customers' emails, phone numbers and street addresses. */
    public record Settings(boolean enabled, boolean shareContacts) {}

    public record Request(String id, String redirectUri, String codeChallenge, String state, Instant expiresAt, String userId,
            Instant codeExpiresAt, Instant redeemedAt, String connectionId) {}

    public record Connection(String id, String userId, String clientName, int sessionVersion, Instant accessExpiresAt, String refreshTokenHash,
            Instant refreshedAt, Instant createdAt, Instant lastUsedAt, Instant expiresAt, Instant revokedAt) {}

    /** Hashes of a connection's tokens. */
    public record TokenHashes(String access, Instant accessExpiresAt, String refresh) {}

    /** Who is asking, on a live connection. */
    public record Session(String connectionId, String userId, boolean shareContacts) {}
}
