package com.geezee.api.auth.service;

import com.geezee.api.auth.domain.SessionUser;
import com.geezee.api.auth.service.AccountEmails.Device;
import com.geezee.api.auth.web.ChangePasswordResponse;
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
    private final SecondFactorService factors;
    private final AccountEmails emails;
    private final GoogleSignIn google;

    public AuthService(UsersService users, UserRepository repository, TokenService tokens, GeezeeProperties config,
                       TransactionalEmailService email, SecondFactorService factors, AccountEmails emails, GoogleSignIn google) {
        this.users = users; this.repository = repository; this.tokens = tokens; this.config = config; this.email = email;
        this.factors = factors; this.emails = emails; this.google = google;
    }

    @Transactional
    public SignUpResponse signUp(String address, String name, String phone, String password, Device device) {
        // An admin address must always be confirmed. Otherwise anyone who knows it could sign up first and run the shop.
        boolean needs = config.auth().requireEmailVerification() || users.isAdminEmail(address);
        var user = users.create(address, name.isEmpty() ? null : name, NigerianPhone.require(phone), hash(password), false);
        if (user == null) {
            throw new ApiStatusException(HttpStatus.CONFLICT,
                    "An account with this email already exists");
        }
        if (needs) { sendCode(user, false); return new SignUpResponse(true, null); }
        return new SignUpResponse(false, start(user, device, true));
    }

    @Transactional
    public TokenResponse signIn(String address, String password, Device device) {
        var user = repository.lockByEmail(address);
        if (user == null) { hash(password); throw invalid("Invalid email or password"); }
        var hash = user.passwordHash();
        if (!PasswordHash.verify(password, hash)) throw invalid("Invalid email or password");
        if ((config.auth().requireEmailVerification() || user.role() == UserRole.ADMIN) && user.emailVerifiedAt() == null)
            throw new ApiStatusException(HttpStatus.UNAUTHORIZED,
                    "Your email is not confirmed yet. Enter the code we sent you, or resend a new code.",
                    "EMAIL_NOT_VERIFIED");
        if (hash.startsWith("scrypt:")) repository.replacePassword(hash(password), user.id(), hash);
        return start(user, device, false);
    }

    /** A wrong code is counted, so it must not roll back. */
    @Transactional(noRollbackFor = ApiStatusException.class)
    public TokenResponse signInSecondStep(String challenge, String code, Device device) {
        var user = factors.redeem(challenge, code);
        emails.signedIn(user, device, false);
        return tokens.issue(user, true);
    }

    @Transactional
    public TokenResponse signInWithGoogle(String credential, Device device) {
        var identity = google.verify(credential);
        var user = repository.findByGoogle(identity.subject());
        if (user != null) return start(user, device, false);
        user = repository.lockByEmail(identity.email());
        boolean isNew = user == null;
        if (isNew) {
            // Being the owner takes a mailbox Google itself runs, or the emailed code.
            if (!identity.ownsAddress() && users.isAdminEmail(identity.email())) throw invalid("Sign up with a password for this email");
            user = users.create(identity.email(), identity.name(), null, User.NO_PASSWORD, identity.ownsAddress());
            if (user == null) throw invalid("Google sign-in did not work. Try again.");
        } else if (user.googleSubject() != null || !identity.ownsAddress()) {
            // Google confirmed this address once but does not run it, so it may belong to someone else now.
            throw new ApiStatusException(HttpStatus.CONFLICT, "This email already has an account. Sign in with your password.");
        } else if (user.emailVerifiedAt() == null) {
            // Someone else may have opened this with an address that was not theirs, so their way in goes.
            repository.claimForGoogle(user.id());
            tokens.revokeAll(user.id());
            emails.changed(user.email(), user, "Google sign-in is linked",
                    "You can now sign in with your Google account. Your old password no longer works. To use a password again, choose Forgot password.");
        } else {
            emails.changed(user.email(), user, "Google sign-in is linked", "You can now sign in with your Google account or your password.");
        }
        repository.linkGoogle(user.id(), identity.subject());
        return start(repository.findById(user.id()), device, isNew);
    }

    /** A session, or a challenge when this account also needs a code. */
    private TokenResponse start(User user, Device device, boolean isNew) {
        if (user.hasSecondFactor()) return TokenResponse.challenge(factors.challenge(user));
        emails.signedIn(user, device, isNew);
        return tokens.issue(user, false);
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
    public TokenResponse confirm(String address, String code, Device device) {
        var user = users.findByEmail(address);
        var otp = "otp:" + code;
        if (user == null) throw invalid("Invalid confirmation code");
        // An already verified account must still prove possession before receiving a session.
        if (!matches(user.emailVerificationCodeHash(), otp) || !repository.confirmEmail(user.id(), otp))
            throw invalid("Invalid or expired confirmation code");
        return start(user, device, true);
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
        return Optional.of(UsersService.session(user, false));
    }

    @Transactional
    public ChangePasswordResponse change(SessionUser session, String old, String proposed) {
        var user = users.findById(session.id());
        if (user == null || !PasswordHash.verify(old, user.passwordHash())
                || !repository.replacePassword(hash(proposed), session.id(), user.passwordHash()))
            throw invalid("Current password is incorrect");
        tokens.revokeAll(session.id());
        return new ChangePasswordResponse(true, tokens.issue(users.findById(session.id()), session.secondFactor()));
    }

    private void sendCode(User user, boolean reset) {
        var code = newCode();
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

    static String newCode() { return Integer.toString(100000 + PasswordHash.RANDOM.nextInt(900000)); }

    private String hash(String password) { return PasswordHash.hash(password, config.auth().scryptLogN()); }
    private static ApiStatusException invalid(String message) {
        return new ApiStatusException(HttpStatus.UNAUTHORIZED, message);
    }
    private static boolean matches(String expected, String otp) {
        return expected != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), otp.getBytes(StandardCharsets.UTF_8));
    }
}
