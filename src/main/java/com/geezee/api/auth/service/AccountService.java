package com.geezee.api.auth.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.repository.AccountDataRepository;
import com.geezee.api.auth.repository.AccountSecurityRepository;
import com.geezee.api.auth.web.TokenResponse;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.domain.UserRole;
import com.geezee.api.users.repository.UserRepository;
import com.geezee.api.web.ApiStatusException;
import java.util.List;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What a signed-in person can do to their own account. Anything serious asks for the password again. */
@Service
public class AccountService {
    public record Security(boolean hasPassword, boolean googleLinked, boolean secondFactorOn, boolean secondFactorRequired,
                           int recoveryCodesLeft) {}
    public record SecondFactorOn(List<String> recoveryCodes, TokenResponse tokens) {}

    private final UserRepository users;
    private final AccountSecurityRepository security;
    private final AccountDataRepository data;
    private final SecondFactorService factors;
    private final TokenService tokens;
    private final AccountEmails emails;
    private final GeezeeProperties config;

    public AccountService(UserRepository users, AccountSecurityRepository security, AccountDataRepository data, SecondFactorService factors,
                          TokenService tokens, AccountEmails emails, GeezeeProperties config) {
        this.users = users; this.security = security; this.data = data; this.factors = factors; this.tokens = tokens;
        this.emails = emails; this.config = config;
    }

    public Security security(SessionUser session) {
        var user = users.findById(session.id());
        return new Security(user.hasPassword(), user.googleSubject() != null, user.hasSecondFactor(), required(user),
                security.recoveryCodesLeft(user.id()));
    }

    @Transactional
    public SecondFactorService.Setup setUpSecondFactor(SessionUser session, String password) {
        return factors.setup(confirmed(session, password, null));
    }

    /** Ends every other session: they were opened without the second step. */
    @Transactional
    public SecondFactorOn enableSecondFactor(SessionUser session, String code) {
        var user = users.lockById(session.id());
        var codes = factors.enable(user, code);
        tokens.revokeAll(user.id());
        emails.changed(user.email(), user, "Two-step sign-in is on", "Signing in now needs your password and a code from your authenticator app.");
        return new SecondFactorOn(codes, tokens.issue(users.findById(user.id()), true));
    }

    @Transactional
    public void disableSecondFactor(SessionUser session, String password, String code) {
        var user = confirmed(session, password, code);
        if (required(user)) throw new ApiStatusException(HttpStatus.FORBIDDEN, "Two-step sign-in has to stay on for the shop owner");
        security.disable(user.id());
        emails.changed(user.email(), user, "Two-step sign-in is off", "Signing in now needs only your password.");
    }

    @Transactional
    public List<String> newRecoveryCodes(SessionUser session, String password, String code) {
        var user = confirmed(session, password, code);
        if (!user.hasSecondFactor()) throw new ApiStatusException(HttpStatus.CONFLICT, "Two-step sign-in is off");
        return factors.newRecoveryCodes(user);
    }

    @Transactional
    public void signOutEverywhere(SessionUser session) {
        // The same order of locks as signing in, so the two cannot block each other.
        users.lockById(session.id());
        tokens.revokeAll(session.id());
    }

    @Transactional
    public void requestEmailChange(SessionUser session, String address, String password, String code) {
        var user = confirmed(session, password, code);
        // ADMIN_EMAILS decides who the owner is, so changing it here would leave the old address able to claim the shop.
        if (user.role() == UserRole.ADMIN)
            throw new ApiStatusException(HttpStatus.FORBIDDEN, "The shop owner's email is part of the site's settings and cannot be changed here");
        if (address.equals(user.email())) throw new ApiStatusException(HttpStatus.BAD_REQUEST, "That is already your email");
        if (users.findByEmail(address) != null) throw taken();
        var emailed = AuthService.newCode();
        security.storeEmailChange(user.id(), address, "otp:" + emailed);
        if (config.auth().logEmailCodes() || !"prod".equals(config.stage()))
            LoggerFactory.getLogger(AccountService.class).info("[auth] email_change for {}: {}", address, emailed);
        emails.send("email_change", address, user, Map.of("code", emailed, "expiryMinutes", "15"));
    }

    /** A wrong code is counted, so it must not roll back. */
    @Transactional(noRollbackFor = ApiStatusException.class)
    public TokenResponse confirmEmailChange(SessionUser session, String code) {
        var user = users.lockById(session.id());
        var address = security.confirmEmailChange(user.id(), "otp:" + code);
        if (address == null) throw new ApiStatusException(HttpStatus.UNAUTHORIZED, "Invalid or expired confirmation code");
        if (users.findByEmail(address) != null) throw taken();
        security.changeEmail(user.id(), address);
        tokens.revokeAll(user.id());
        emails.changed(user.email(), user, "Your email address was changed",
                "You now sign in with " + address + ". This address no longer opens your account.");
        return tokens.issue(users.findById(user.id()), session.secondFactor());
    }

    public JsonNode export(SessionUser session) { return data.export(session.id()); }

    @Transactional
    public void delete(SessionUser session, String password, String code) {
        var user = confirmed(session, password, code);
        if (user.role() == UserRole.ADMIN)
            throw new ApiStatusException(HttpStatus.FORBIDDEN, "The shop owner's account cannot be deleted here");
        data.erase(user.id(), user.email(), user.emailVerifiedAt() != null);
        emails.changed(user.email(), user, "Your account is deleted",
                "We kept only your past orders, which our tax records need. Any order on its way will still reach you.");
    }

    /** The account, once they have shown again that it is theirs. */
    private User confirmed(SessionUser session, String password, String code) {
        var user = users.lockById(session.id());
        if (!user.hasPassword()) throw new ApiStatusException(HttpStatus.BAD_REQUEST, "Create a password first", "PASSWORD_NOT_SET");
        if (!PasswordHash.verify(password, user.passwordHash()))
            throw new ApiStatusException(HttpStatus.UNAUTHORIZED, "Password is incorrect");
        if (user.hasSecondFactor()) factors.require(user, code);
        return user;
    }

    private boolean required(User user) { return user.role() == UserRole.ADMIN && config.auth().requireAdminSecondFactor(); }
    private static ApiStatusException taken() {
        return new ApiStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
    }
}
