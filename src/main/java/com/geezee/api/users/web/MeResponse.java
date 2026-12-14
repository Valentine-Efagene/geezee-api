package com.geezee.api.users.web;

import com.geezee.api.users.domain.UserRole;

public record MeResponse(String id, String email, String name, UserRole role, String createdAt) {}
