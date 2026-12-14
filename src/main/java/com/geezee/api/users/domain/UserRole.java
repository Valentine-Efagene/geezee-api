package com.geezee.api.users.domain;

import com.fasterxml.jackson.annotation.JsonValue;

public enum UserRole {
    USER("user"), ADMIN("admin");

    private final String value;
    UserRole(String value) { this.value = value; }
    @JsonValue public String value() { return value; }
    public static UserRole fromValue(String value) {
        return switch (value) {
            case "user" -> USER;
            case "admin" -> ADMIN;
            default -> throw new IllegalArgumentException("Unknown user role: " + value);
        };
    }
}
