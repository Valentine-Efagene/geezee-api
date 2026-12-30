package com.geezee.api.users.domain;

import java.time.Instant;

public record User(String id, String email, String name, String phone, UserRole role, String passwordHash,
        Instant emailVerifiedAt, String emailVerificationCodeHash, String passwordResetCodeHash, Instant createdAt,
        int sessionVersion, String totpSecret, Instant totpEnabledAt, String googleSubject) {
    /** Stored for someone who only signs in with Google. It is no hash, so no password matches it. */
    public static final String NO_PASSWORD = "none";

    public boolean hasPassword() { return !NO_PASSWORD.equals(passwordHash); }
    public boolean hasSecondFactor() { return totpEnabledAt != null; }
}
