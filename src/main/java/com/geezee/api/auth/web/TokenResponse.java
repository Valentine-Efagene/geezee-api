package com.geezee.api.auth.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.geezee.api.users.web.UserProfile;

/** A session, or only a {@code challenge} when the account also needs a code: send both to /auth/token/second-factor. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TokenResponse(String accessToken, String refreshToken, Long expiresIn, UserProfile user, String challenge) {
    public TokenResponse(String accessToken, String refreshToken, long expiresIn, UserProfile user) {
        this(accessToken, refreshToken, expiresIn, user, null);
    }
    public static TokenResponse challenge(String challenge) { return new TokenResponse(null, null, null, null, challenge); }
}
