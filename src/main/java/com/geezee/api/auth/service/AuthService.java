package com.geezee.api.auth.service;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.web.SignUpResponse;
import com.geezee.api.auth.web.TokenResponse;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.notifications.service.TransactionalEmailService;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.domain.UserRole;
import com.geezee.api.users.repository.UserRepository;
import com.geezee.api.users.service.UsersService;
import com.geezee.api.web.ApiStatusException;
import com.geezee.api.web.NigerianPhone;
import com.geezee.api.web.OkResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static com.geezee.api.web.OkResponse.OK;

@Service
public class AuthService {
    private final UsersService users;
    private final UserRepository repository;
    private final TokenService tokens;
    private final GeezeeProperties config;
    private final TransactionalEmailService email;

    public AuthService(UsersService users, UserRepository repository, TokenService tokens, GeezeeProperties config,
                       TransactionalEmailService email) {
        this.users = users; this.repository = repository; this.tokens = tokens; this.config = config; this.email = email;
    }

    @Transactional
    public SignUpResponse signUp(String address, String name, String phone, String password) {
        // An admin address must always be confirmed. Otherwise anyone who knows it could sign up first and run the shop.
        boolean needs = config.auth().requireEmailVerification() || users.isAdminEmail(address);
        var user = users.create(address, name.isEmpty() ? null : name, NigerianPhone.require(phone), hash(password), !needs);
        if (user == null) {
            throw new ApiStatusException(HttpStatus.CONFLICT,
                    "An account with this email already exists");
        }
        if (needs) { sendCode(user, false); return new SignUpResponse(true, null); }
        return new SignUpResponse(false, tokens.issue(user));
    }

    @Transactional
    public TokenResponse signIn(String address, String password) {
        var user = repository.lockByEmail(address);
        if (user == null) { hash(password); throw invalid("Invalid email or password"); }
        var hash = user.passwordHash();
        if (!PasswordHash.verify(password, hash)) throw invalid("Invalid email or password");
        if ((config.auth().requireEmailVerification() || user.role() == UserRole.ADMIN) && user.emailVerifiedAt() == null)
            throw new ApiStatusException(HttpStatus.UNAUTHORIZED,
                    "Your email is not confirmed yet. Enter the code we sent you, or resend a new code.",
                    "EMAIL_NOT_VERIFIED");
        if (hash.startsWith("scrypt:")) repository.replacePassword(hash(password), user.id(), hash);
        return tokens.issue(user);
    }

    public OkResponse resend(String address) {
        var user = users.findByEmail(address);
        if (user != null && user.emailVerifiedAt() == null) sendCode(user, false);
        return OK;
    }

    public OkResponse forgot(String address) {
        var user = users.findByEmail(address);
        if (user != null) sendCode(user, true);
        return OK;
    }

    @Transactional
    public TokenResponse confirm(String address, String code) {
        var user = users.findByEmail(address);
        var otp = "otp:" + code;
        if (user == null) throw invalid("Invalid confirmation code");
        // An already verified account must still prove possession before receiving a session.
        if (!matches(user.emailVerificationCodeHash(), otp) || !repository.confirmEmail(user.id(), otp))
            throw invalid("Invalid or expired confirmation code");
        return tokens.issue(user);
    }

    @Transactional
    public OkResponse reset(String address, String code, String password) {
        var user = users.findByEmail(address);
        var otp = "otp:" + code;
        if (user == null) throw invalid("Invalid reset code");
        if (!matches(user.passwordResetCodeHash(), otp) || !repository.resetPassword(hash(password), user.id(), otp))
            throw invalid("Invalid or expired reset code");
        tokens.revokeAll(user.id());
        return OK;
    }

    /** Validates admin credentials for HTTP Basic on {@code /docs} (no tokens issued). */
    public Optional<SessionUser> authenticateAdminCredentials(String address, String password) {
        var user = users.findByEmail(address);
        if (user == null) {
            hash(password);
            return Optional.empty();
        }
        if (!PasswordHash.verify(password, user.passwordHash())) return Optional.empty();
        if (user.role() != UserRole.ADMIN || user.emailVerifiedAt() == null) return Optional.empty();
        return Optional.of(UsersService.session(user));
    }

    @Transactional
    public OkResponse change(SessionUser session, String old, String proposed) {
        var user = users.findById(session.id());
        if (user == null || !PasswordHash.verify(old, user.passwordHash())
                || !repository.replacePassword(hash(proposed), session.id(), user.passwordHash()))
            throw invalid("Current password is incorrect");
        tokens.revokeAll(session.id());
        return OK;
    }

    private void sendCode(User user, boolean reset) {
        var code = Integer.toString(100000 + PasswordHash.RANDOM.nextInt(900000));
        String field = reset ? "password_reset" : "email_verification";
        repository.storeCode(user.id(), "otp:" + code, reset);
        if (config.auth().logEmailCodes() || !"prod".equals(config.stage()))
            LoggerFactory.getLogger(AuthService.class).info("[auth] {} for {}: {}", field, user.email(), code);
        Runnable send = () -> email.sendTemplateSafe(field, user.email(), Map.of(
                "greeting", user.name() == null ? "Hello," : "Hello " + user.name() + ",",
                "code", code, "expiryMinutes", "15"));
        if (TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { send.run(); }
            });
        else send.run();
    }

    private String hash(String password) { return PasswordHash.hash(password, config.auth().scryptLogN()); }
    private static ApiStatusException invalid(String message) {
        return new ApiStatusException(HttpStatus.UNAUTHORIZED, message);
    }
    private static boolean matches(String expected, String otp) {
        return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), otp.getBytes(StandardCharsets.UTF_8));
    }
}
