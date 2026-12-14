package com.geezee.api.health.web;

import com.fasterxml.jackson.annotation.JsonInclude;

public final class HealthResponseTypes {
    private HealthResponseTypes() {}

    public record HealthResponse(String status, Checks info, Checks error, Checks details) {}

    public record Checks(@JsonInclude(JsonInclude.Include.NON_NULL) Database database) {}

    public record Database(String status, @JsonInclude(JsonInclude.Include.NON_NULL) String message) {}
}
