package com.geezee.api.waitlist.domain;

import java.time.Instant;

public record WaitlistEntry(String id, String productId, String name, String email, String phone, String preferredLength,
        Instant createdAt, Instant notifiedAt, String notifyStatus, String notifyError) {
    public record Product(String id, String name, String slug) {}

    public record Member(String id, String email) {}
}
