package com.geezee.api.auth.domain;

import com.geezee.api.users.domain.UserRole;
import java.time.Instant;

public record SessionUser(String id, String email, String name, String phone, UserRole role, Instant createdAt,
        /** They also gave a code from their phone. */ boolean secondFactor) {}
