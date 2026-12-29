package com.geezee.api.users.web;

import com.geezee.api.users.domain.UserRole;

public record UserProfile(String id, String email, String name, String phone, UserRole role) {}
