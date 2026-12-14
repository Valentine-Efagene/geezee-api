package com.geezee.api.auth.web;

import com.fasterxml.jackson.annotation.JsonInclude;

public record SignUpResponse(boolean needsConfirmation,
        @JsonInclude(JsonInclude.Include.NON_NULL) TokenResponse tokens) {}
