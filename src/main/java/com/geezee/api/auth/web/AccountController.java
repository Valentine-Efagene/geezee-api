package com.geezee.api.auth.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.service.AccountService;
import com.geezee.api.auth.service.SecondFactorService;
import com.geezee.api.config.ApiRateLimits;
import com.geezee.api.web.OkResponse;
import com.geezee.api.web.RequestFields.Text;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import static com.geezee.api.web.OkResponse.OK;
import static com.geezee.api.web.RequestFields.EMAIL;

@RestController
@RequestMapping("/me")
class AccountController {
    record Password(@Text @NotNull @Size(max = 128) String password) {}
    /** {@code code} is needed once two-step sign-in is on. */
    record Confirmation(@Text @NotNull @Size(max = 128) String password, @Text @Size(max = 32) String code) {}
    record Code(@Text @NotNull @Size(min = 1, max = 32) String code) {}
    record NewEmail(@Text @NotNull @Size(min = 3, max = 320) @Pattern(regexp = EMAIL) String email,
                    @Text @NotNull @Size(max = 128) String password, @Text @Size(max = 32) String code) {}
    record RecoveryCodes(List<String> recoveryCodes) {}

    private final AccountService account;
    private final ApiRateLimits limits;
    AccountController(AccountService account, ApiRateLimits limits) { this.account = account; this.limits = limits; }

    @GetMapping("/security")
    AccountService.Security security(@AuthenticationPrincipal SessionUser me) { return account.security(me); }

    @PostMapping("/second-factor/setup")
    SecondFactorService.Setup setUp(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody Password body) {
        limits.account(request, me.email());
        return account.setUpSecondFactor(me, body.password());
    }

    @PostMapping("/second-factor/enable")
    AccountService.SecondFactorOn enable(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody Code body) {
        limits.account(request, me.email());
        return account.enableSecondFactor(me, body.code());
    }

    @PostMapping("/second-factor/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disable(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody Confirmation body) {
        limits.account(request, me.email());
        account.disableSecondFactor(me, body.password(), body.code());
    }

    @PostMapping("/second-factor/recovery-codes")
    RecoveryCodes recoveryCodes(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody Confirmation body) {
        limits.account(request, me.email());
        return new RecoveryCodes(account.newRecoveryCodes(me, body.password(), body.code()));
    }

    @PostMapping("/sign-out-everywhere")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void signOutEverywhere(@AuthenticationPrincipal SessionUser me) { account.signOutEverywhere(me); }

    @PostMapping("/email")
    OkResponse changeEmail(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody NewEmail body) {
        limits.account(request, me.email());
        account.requestEmailChange(me, body.email().toLowerCase(Locale.ROOT), body.password(), body.code());
        return OK;
    }

    @PostMapping("/email/confirm")
    TokenResponse confirmEmail(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody Code body) {
        limits.account(request, me.email());
        return account.confirmEmailChange(me, body.code().trim());
    }

    @GetMapping("/export")
    JsonNode export(@AuthenticationPrincipal SessionUser me) { return account.export(me); }

    @PostMapping("/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal SessionUser me, HttpServletRequest request, @Valid @RequestBody Confirmation body) {
        limits.account(request, me.email());
        account.delete(me, body.password(), body.code());
    }
}
