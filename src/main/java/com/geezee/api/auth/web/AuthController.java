package com.geezee.api.auth.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.service.AuthService;
import com.geezee.api.auth.service.TokenService;
import com.geezee.api.config.ApiRateLimits;
import com.geezee.api.web.OkResponse;
import com.geezee.api.web.PatchField;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.geezee.api.auth.web.AuthRequests.*;
import static com.geezee.api.web.RequestFields.*;

@RestController
public class AuthController {
    private final AuthService auth;
    private final TokenService tokens;
    private final ApiRateLimits limits;

    public AuthController(AuthService auth, TokenService tokens, ApiRateLimits limits) {
        this.auth = auth; this.tokens = tokens; this.limits = limits;
    }

    @PostMapping("/auth/sign-up")
    @ResponseStatus(HttpStatus.CREATED)
    SignUpResponse signUp(@Valid @RequestBody SignUp body) {
        var name = (optionalName(body.givenName(), "givenName") + " " + optionalName(body.familyName(), "familyName")).trim();
        return auth.signUp(body.email().toLowerCase(Locale.ROOT), name, body.phone(), body.password());
    }

    @PostMapping("/auth/token")
    TokenResponse signIn(HttpServletRequest request, @Valid @RequestBody SignIn body) {
        return auth.signIn(account(request, body.email()), body.password());
    }

    @PostMapping("/auth/token/refresh")
    TokenResponse refresh(@Valid @RequestBody Refresh body) { return tokens.refresh(body.refreshToken()); }

    @PostMapping("/auth/token/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@Valid @RequestBody Refresh body) { tokens.revoke(body.refreshToken()); }

    @PostMapping("/auth/resend-confirmation")
    OkResponse resend(HttpServletRequest request, @Valid @RequestBody Account body) {
        return auth.resend(account(request, body.email()));
    }

    @PostMapping("/auth/forgot-password")
    OkResponse forgot(HttpServletRequest request, @Valid @RequestBody Account body) {
        return auth.forgot(account(request, body.email()));
    }

    @PostMapping("/auth/confirm-email")
    TokenResponse confirm(HttpServletRequest request, @Valid @RequestBody Confirm body) {
        return auth.confirm(account(request, body.email()), required(body.code().trim(), "code", 1, Integer.MAX_VALUE));
    }

    @PostMapping("/auth/reset-password")
    OkResponse reset(HttpServletRequest request, @Valid @RequestBody Reset body) {
        return auth.reset(account(request, body.email()), required(body.code().trim(), "code", 1, Integer.MAX_VALUE), body.password());
    }

    @PostMapping("/auth/change-password")
    OkResponse change(@AuthenticationPrincipal SessionUser session, @Valid @RequestBody Change body) {
        return auth.change(session, body.previousPassword(), body.proposedPassword());
    }

    private String account(HttpServletRequest request, String address) {
        String email = address.toLowerCase(Locale.ROOT);
        limits.account(request, email);
        return email;
    }

    private static String optionalName(PatchField<String> field, String name) {
        return field == null ? "" : required(trim(field.value()), name, 1, 80);
    }
}
