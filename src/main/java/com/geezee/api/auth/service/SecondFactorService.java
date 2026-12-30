package com.geezee.api.auth.service;

import com.geezee.api.auth.repository.AccountSecurityRepository;
import com.geezee.api.config.GeezeeProperties;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.repository.UserRepository;
import com.geezee.api.web.ApiStatusException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Codes from an authenticator app, and recovery codes for when the phone is lost. Callers hold the transaction. */
@Service
public class SecondFactorService {
    public record Setup(String secret, String otpauthUrl) {}
    private static final int RECOVERY_CODES = 10, TRIES_AN_HOUR = 20;
    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyz23456789";

    private final AccountSecurityRepository repository;
    private final UserRepository users;
    private final GeezeeProperties config;

    public SecondFactorService(AccountSecurityRepository repository, UserRepository users, GeezeeProperties config) {
        this.repository = repository; this.users = users; this.config = config;
    }

    public Setup setup(User user) {
        if (user.hasSecondFactor()) throw new ApiStatusException(HttpStatus.CONFLICT, "Two-step sign-in is already on");
        var secret = random(20);
        repository.storeSecret(user.id(), encrypt(secret));
        var text = Totp.base32(secret);
        var label = URLEncoder.encode("Geezee Hairs:" + user.email(), StandardCharsets.UTF_8).replace("+", "%20");
        return new Setup(text, "otpauth://totp/" + label + "?secret=" + text + "&issuer=Geezee%20Hairs");
    }

    /** Gives the recovery codes. They cannot be shown again. */
    public List<String> enable(User user, String code) {
        if (user.hasSecondFactor()) throw new ApiStatusException(HttpStatus.CONFLICT, "Two-step sign-in is already on");
        if (user.totpSecret() == null || !appCode(user, code)) throw wrongCode();
        repository.enable(user.id());
        return newRecoveryCodes(user);
    }

    public List<String> newRecoveryCodes(User user) {
        var codes = Stream.generate(SecondFactorService::recoveryCode).limit(RECOVERY_CODES).toList();
        repository.replaceRecoveryCodes(user.id(), codes.stream().map(SecondFactorService::hash).toList());
        return codes;
    }

    /** Takes an app code or a recovery code. Each works once. */
    public void require(User user, String code) {
        if (code == null || !appCode(user, code) && !repository.useRecoveryCode(user.id(), hash(plain(code)))) throw wrongCode();
    }

    public String challenge(User user) {
        var token = Base64.getUrlEncoder().withoutPadding().encodeToString(random(32));
        repository.insertChallenge(hash(token), user.id());
        return token;
    }

    /** The user, once the code is right. A wrong try must be committed, so the caller must not roll back. */
    public User redeem(String challenge, String code) {
        var userId = repository.tryChallenge(hash(challenge));
        if (userId == null) throw new ApiStatusException(HttpStatus.UNAUTHORIZED,
                "This sign-in has expired. Enter your password again.", "CHALLENGE_EXPIRED");
        if (repository.recentTries(userId) > TRIES_AN_HOUR)
            throw new ApiStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Wait an hour and try again.");
        var user = users.findById(userId);
        require(user, code);
        repository.deleteChallenge(hash(challenge));
        return user;
    }

    private boolean appCode(User user, String code) {
        var digits = code.replaceAll("\\s", "");
        if (!digits.matches("\\d{6}")) return false;
        long step = Totp.match(decrypt(user.totpSecret()), digits, Instant.now());
        return step >= 0 && repository.useStep(user.id(), step);
    }

    private static ApiStatusException wrongCode() {
        return new ApiStatusException(HttpStatus.UNAUTHORIZED, "That code is not right. Check it and try again.", "WRONG_CODE");
    }

    private static String recoveryCode() {
        var code = new StringBuilder();
        for (int i = 0; i < 10; i++) code.append(LETTERS.charAt(PasswordHash.RANDOM.nextInt(LETTERS.length())));
        return code.insert(5, '-').toString();
    }
    private static String plain(String code) {
        var letters = code.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return letters.length() == 10 ? letters.substring(0, 5) + "-" + letters.substring(5) : letters;
    }

    static String hash(String value) {
        try { return Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    private static byte[] random(int n) { var bytes = new byte[n]; PasswordHash.RANDOM.nextBytes(bytes); return bytes; }

    // The key comes from JWT_SECRET. After changing that secret, app codes stop working and recovery codes still do.
    private SecretKeySpec key() throws GeneralSecurityException {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(config.auth().secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return new SecretKeySpec(mac.doFinal("geezee totp secret v1".getBytes(StandardCharsets.UTF_8)), "AES");
    }
    private String encrypt(byte[] secret) {
        try {
            var iv = random(12);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            var sealed = cipher.doFinal(secret);
            var all = Arrays.copyOf(iv, iv.length + sealed.length);
            System.arraycopy(sealed, 0, all, iv.length, sealed.length);
            return Base64.getEncoder().encodeToString(all);
        } catch (GeneralSecurityException ex) { throw new IllegalStateException(ex); }
    }
    private byte[] decrypt(String stored) {
        try {
            var all = Base64.getDecoder().decode(stored);
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            return cipher.doFinal(all, 12, all.length - 12);
        } catch (GeneralSecurityException ex) {
            // Sealed under an older JWT_SECRET: no app code can match, but a recovery code can.
            return random(20);
        }
    }
}
