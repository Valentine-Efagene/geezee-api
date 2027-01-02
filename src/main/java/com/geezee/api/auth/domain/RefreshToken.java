package com.geezee.api.auth.domain;

import tools.jackson.databind.JsonNode;
import java.time.Instant;

public record RefreshToken(String id, String familyId, String userId, Instant expiresAt,
        Instant familyExpiresAt, Instant usedAt, boolean familyRevoked, JsonNode claims) {
    public record Family(String userId, String familyId) {}
}
