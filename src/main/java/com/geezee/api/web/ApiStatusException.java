package com.geezee.api.web;

import org.springframework.http.HttpStatus;

public class ApiStatusException extends RuntimeException {
    public final HttpStatus status;
    public final String code;

    public ApiStatusException(HttpStatus status, String message) {
        this(status, message, null);
    }

    public ApiStatusException(HttpStatus status, String message, String code) {
        super(message);
        this.status = status;
        this.code = code;
    }
}