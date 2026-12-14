package com.geezee.api.auth.domain;

import com.geezee.api.users.domain.UserRole;
import java.time.Instant;

public record SessionUser(String id, String email, String name, UserRole role, Instant createdAt) {}
