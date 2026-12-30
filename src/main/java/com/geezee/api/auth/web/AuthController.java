package com.geezee.api.auth.web;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.service.AccountEmails.Device;
import com.geezee.api.auth.service.AuthService;
import com.geezee.api.auth.service.BreachedPasswords;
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
    private final BreachedPasswords passwords;

    public AuthController(AuthService auth, TokenService tokens, ApiRateLimits limits, BreachedPasswords passwords) {
        this.auth = auth; this.tokens = tokens; this.limits = limits; this.passwords = passwords;
    }

    @PostMapping("/auth/sign-up")
    @ResponseStatus(HttpStatus.CREATED)
    SignUpResponse signUp(HttpServletRequest request, @Valid @RequestBody SignUp body) {
        var name = (optionalName(body.givenName(), "givenName") + " " + optionalName(body.familyName(), "familyName")).trim();
        passwords.requireUnknown(body.password());
        return auth.signUp(body.email().toLowerCase(Locale.ROOT), name, body.phone(), body.password(), device(request, body.deviceId()));
    }

    @PostMapping("/auth/token")
    TokenResponse signIn(HttpServletRequest request, @Valid @RequestBody SignIn body) {
        return auth.signIn(account(request, body.email()), body.password(), device(request, body.deviceId()));
    }

    @PostMapping("/auth/token/second-factor")
    TokenResponse secondStep(HttpServletRequest request, @Valid @RequestBody SecondStep body) {
        return auth.signInSecondStep(body.challenge(), body.code(), device(request, body.deviceId()));
    }

    @PostMapping("/auth/google")
    TokenResponse google(HttpServletRequest request, @Valid @RequestBody Google body) {
        return auth.signInWithGoogle(body.credential(), device(request, body.deviceId()));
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
        return auth.confirm(account(request, body.email()), required(body.code().trim(), "code", 1, Integer.MAX_VALUE), device(request, body.deviceId()));
    }

    @PostMapping("/auth/reset-password")
    OkResponse reset(HttpServletRequest request, @Valid @RequestBody Reset body) {
        // Before the code is used up, so they can try another password with it.
        String email = account(request, body.email());
        passwords.requireUnknown(body.password());
        return auth.reset(email, required(body.code().trim(), "code", 1, Integer.MAX_VALUE), body.password());
    }

    @PostMapping("/auth/change-password")
    ChangePasswordResponse change(@AuthenticationPrincipal SessionUser session, @Valid @RequestBody Change body) {
        passwords.requireUnknown(body.proposedPassword());
        return auth.change(session, body.previousPassword(), body.proposedPassword());
    }

    private String account(HttpServletRequest request, String address) {
        String email = address.toLowerCase(Locale.ROOT);
        limits.account(request, email);
        return email;
    }

    private static Device device(HttpServletRequest request, String id) { return new Device(id, request.getHeader("User-Agent")); }

    private static String optionalName(PatchField<String> field, String name) {
        return field == null ? "" : required(trim(field.value()), name, 1, 80);
    }
}
