package com.geezee.api.waitlist.domain;

import java.time.Instant;

public record WaitlistEntry(String id, String productId, String name, String email, String phone, String preferredLength,
        Instant createdAt, Instant notifiedAt, String notifyStatus, String notifyError,
        String variantId, String variantLabel) {
    public record Product(String id, String name, String slug) {}

    /** One person to tell that one option is back. */
    public record Alert(String id, String name, String email, String variantId, String variantLabel, String productName, String slug) {}

    public record Member(String id, String email) {}
}
