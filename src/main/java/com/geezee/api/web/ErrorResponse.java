package com.geezee.api.web;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ErrorResponse(int statusCode, String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) String code,
        @JsonInclude(JsonInclude.Include.NON_NULL) String error) {

    public ErrorResponse(int statusCode, String message) {
        this(statusCode, message, null, null);
    }
}
