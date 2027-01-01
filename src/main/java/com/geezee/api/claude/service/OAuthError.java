package com.geezee.api.claude.service;

/** Sent to Claude as an OAuth error (RFC 6749, section 5.2). */
public class OAuthError extends RuntimeException {
    public final String code;

    public OAuthError(String code, String message) { super(message); this.code = code; }
}
