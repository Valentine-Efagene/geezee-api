package com.geezee.api.users.domain;

import java.time.Instant;

public record User(String id, String email, String name, String phone, UserRole role, String passwordHash,
        Instant emailVerifiedAt, String emailVerificationCodeHash, String passwordResetCodeHash, Instant createdAt) {}
