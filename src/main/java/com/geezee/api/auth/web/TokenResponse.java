package com.geezee.api.auth.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.geezee.api.users.web.UserProfile;

public record TokenResponse(String accessToken, String refreshToken, long expiresIn,
        @JsonInclude(JsonInclude.Include.NON_NULL) UserProfile user) {}
