package com.geezee.api.e2e.accountsecurity;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.auth.service.Totp;
import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Account security", purpose = "A second step guards sign-in, new browsers are reported, and people can move, copy or erase their own account.")
class AccountSecurityE2eTest extends ApiE2eTest {
    private static final String EMAIL = "ada@example.test", MOVED = "ada.new@example.test", LAPTOP = "laptop-0123456789", PHONE = "phone-01234567890";
    private String access, secret;
    private List<String> recovery;

    @BeforeEach void freshLimits() { clearRateLimits(); }

    private Response signIn(String email, String device) {
        return post("/auth/token", map("email", email, "password", PASSWORD, "deviceId", device));
    }
    /** Forgets the last one used, so the test need not wait 30 seconds for each code. */
    private String nextCode() {
        db.update("update users set totp_last_step=null where email in (?,?)", EMAIL, MOVED);
        return Totp.code(Totp.fromBase32(secret), Totp.step(Instant.now()));
    }
    private long mails(String to, String subject) {
        return providers.mails.stream().filter(m -> m.to().equals(to) && m.subject().contains(subject)).count();
    }
    private static String token(Response response) { return response.expect(200).body().path("accessToken").asString(); }

    @Test @Order(1) @DisplayName("The browser used to sign up is known; a new one is reported by email, once")
    void reportsNewBrowsers() {
        access = post("/auth/sign-up", map("email", EMAIL, "password", PASSWORD, "phone", "08031234567", "givenName", "Ada", "deviceId", LAPTOP))
                .expect(201).body().path("tokens").path("accessToken").asString();
        signIn(EMAIL, LAPTOP).expect(200);
        assertEquals(0, mails(EMAIL, "New sign-in"));
        send("POST", "/auth/token", map("email", EMAIL, "password", PASSWORD, "deviceId", PHONE), null,
                Map.of("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) Version/19 Safari/604")).expect(200);
        signIn(EMAIL, PHONE).expect(200);
        assertEquals(1, mails(EMAIL, "New sign-in"));
        var mail = providers.mails.get(providers.mails.size() - 1);
        assertTrue(mail.text().contains("Safari on iPhone") && mail.text().contains("http://shop.test/settings/security"), mail.text());
        assertFalse(mail.text().contains("{{"), mail.text());
    }

    @Test @Order(2) @DisplayName("Signing out everywhere ends every session at once")
    void signsOutEverywhere() {
        var other = signIn(EMAIL, PHONE).expect(200).body();
        post("/me/sign-out-everywhere", null, access).expect(204);
        get("/me", access).expect(401);
        get("/me", other.path("accessToken").asString()).expect(401);
        post("/auth/token/refresh", Map.of("refreshToken", other.path("refreshToken").asString())).expect(401);
        access = token(signIn(EMAIL, LAPTOP));
    }

    @Test @Order(3) @DisplayName("Turning on the second step needs the password and a working code, and ends other sessions")
    void enrols() {
        post("/me/second-factor/setup", Map.of("password", "wrong-password"), access).expect(401);
        var setup = post("/me/second-factor/setup", Map.of("password", PASSWORD), access).expect(200).body();
        secret = setup.path("secret").asString();
        assertTrue(setup.path("otpauthUrl").asString().startsWith("otpauth://totp/Geezee%20Hairs%3Aada%40example.test?secret=" + secret), setup.toString());
        assertNotEquals(secret, db.queryForObject("select totp_secret from users where email=?", String.class, EMAIL), "stored encrypted");
        post("/me/second-factor/enable", Map.of("code", "000000"), access).expect(401);
        assertFalse(signIn(EMAIL, LAPTOP).expect(200).body().has("challenge"), "not on until a code worked");
        var on = post("/me/second-factor/enable", Map.of("code", nextCode()), access).expect(200).body();
        recovery = new java.util.ArrayList<>();
        on.path("recoveryCodes").forEach(c -> recovery.add(c.asString()));
        assertEquals(10, recovery.size());
        get("/me", access).expect(401);
        access = on.path("tokens").path("accessToken").asString();
        var security = get("/me/security", access).expect(200).body();
        assertTrue(security.path("secondFactorOn").asBoolean() && !security.path("secondFactorRequired").asBoolean(), security.toString());
        assertEquals(10, security.path("recoveryCodesLeft").asInt());
        assertEquals(1, mails(EMAIL, "Two-step sign-in is on"));
    }

    @Test @Order(4) @DisplayName("The password alone no longer opens the account, and a code works once")
    void asksForTheCode() {
        var first = signIn(EMAIL, LAPTOP).expect(200).body();
        assertEquals(1, first.size(), "only a challenge: " + first);
        var challenge = first.path("challenge").asString();
        post("/auth/token/second-factor", Map.of("challenge", challenge, "code", "000000")).expect(401);
        var code = nextCode();
        token(post("/auth/token/second-factor", Map.of("challenge", challenge, "code", code)));
        post("/auth/token/second-factor", Map.of("challenge", challenge, "code", code)).expect(401);
        var second = signIn(EMAIL, LAPTOP).expect(200).body().path("challenge").asString();
        assertEquals("WRONG_CODE", post("/auth/token/second-factor", Map.of("challenge", second, "code", code)).expect(401).body().path("code").asString());
    }

    @Test @Order(5) @DisplayName("Five wrong codes end the sign-in, and twenty in an hour pause it")
    void limitsGuesses() {
        var challenge = signIn(EMAIL, LAPTOP).expect(200).body().path("challenge").asString();
        for (int i = 0; i < 5; i++) post("/auth/token/second-factor", Map.of("challenge", challenge, "code", "000000")).expect(401);
        assertEquals("CHALLENGE_EXPIRED", post("/auth/token/second-factor", Map.of("challenge", challenge, "code", nextCode())).expect(401).body().path("code").asString());
        db.update("update sign_in_challenges set attempts=20");
        var next = signIn(EMAIL, LAPTOP).expect(200).body().path("challenge").asString();
        post("/auth/token/second-factor", Map.of("challenge", next, "code", nextCode())).expect(429);
        db.update("delete from sign_in_challenges");
    }

    @Test @Order(6) @DisplayName("A recovery code signs in once, however it is typed")
    void recovers() {
        var typed = " " + recovery.get(0).toUpperCase().replace("-", "") + " ";
        var challenge = signIn(EMAIL, LAPTOP).expect(200).body().path("challenge").asString();
        token(post("/auth/token/second-factor", Map.of("challenge", challenge, "code", typed)));
        var again = signIn(EMAIL, LAPTOP).expect(200).body().path("challenge").asString();
        post("/auth/token/second-factor", Map.of("challenge", again, "code", typed)).expect(401);
        assertEquals(9, get("/me/security", access).expect(200).body().path("recoveryCodesLeft").asInt());
        var fresh = post("/me/second-factor/recovery-codes", Map.of("password", PASSWORD, "code", nextCode()), access).expect(200).body();
        assertEquals(10, fresh.path("recoveryCodes").size());
        var old = signIn(EMAIL, LAPTOP).expect(200).body().path("challenge").asString();
        post("/auth/token/second-factor", Map.of("challenge", old, "code", recovery.get(1))).expect(401);
    }

    @Test @Order(7) @DisplayName("Changing the password keeps the second step and gives this browser a new session")
    void changesPassword() {
        var changed = post("/auth/change-password", Map.of("previousPassword", PASSWORD, "proposedPassword", PASSWORD), access).expect(200).body();
        get("/me", access).expect(401);
        access = changed.path("tokens").path("accessToken").asString();
        get("/me", access).expect(200);
        assertTrue(signIn(EMAIL, LAPTOP).expect(200).body().has("challenge"));
    }

    @Test @Order(8) @DisplayName("A new email needs the code sent to it, and the old address is told")
    void changesEmail() {
        signUp("taken@example.test");
        post("/me/email", map("email", MOVED, "password", PASSWORD), access).expect(401);
        post("/me/email", map("email", "taken@example.test", "password", PASSWORD, "code", nextCode()), access).expect(409);
        post("/me/email", map("email", MOVED, "password", PASSWORD, "code", nextCode()), access).expect(200);
        assertEquals(EMAIL, get("/me", access).expect(200).body().path("email").asString(), "nothing changes before the code");
        post("/me/email/confirm", Map.of("code", "000000"), access).expect(401);
        access = token(post("/me/email/confirm", Map.of("code", emailedCode(MOVED)), access));
        assertEquals(MOVED, get("/me", access).expect(200).body().path("email").asString());
        assertEquals(1, mails(EMAIL, "Your email address was changed"));
        signIn(EMAIL, LAPTOP).expect(401);
        signIn(MOVED, LAPTOP).expect(200);
    }

    @Test @Order(9) @DisplayName("Five wrong codes stop an email change, even with the right one after")
    void limitsEmailGuesses() {
        post("/me/email", map("email", "third@example.test", "password", PASSWORD, "code", nextCode()), access).expect(200);
        for (int i = 0; i < 5; i++) { clearRateLimits(); post("/me/email/confirm", Map.of("code", "000000"), access).expect(401); }
        clearRateLimits();
        post("/me/email/confirm", Map.of("code", emailedCode("third@example.test")), access).expect(401);
    }

    @Test @Order(10) @DisplayName("The second step can be turned off again with the password and a code")
    void turnsOff() {
        post("/me/second-factor/disable", Map.of("password", PASSWORD), access).expect(401);
        post("/me/second-factor/disable", Map.of("password", PASSWORD, "code", nextCode()), access).expect(204);
        assertFalse(signIn(MOVED, LAPTOP).expect(200).body().has("challenge"));
        access = token(signIn(MOVED, LAPTOP));
    }

    @Test @Order(11) @DisplayName("The second step is optional for the owner, who still cannot move or delete the account")
    void guardsTheOwner() {
        signUp(ADMIN);
        var before = token(post("/auth/confirm-email", Map.of("email", ADMIN, "code", emailedCode(ADMIN))));
        get("/admin/dashboard", before).expect(200);
        var owner = secondFactor(before);
        get("/admin/dashboard", owner.token()).expect(200);
        get("/admin/dashboard", before).expect(401);
        for (var path : List.of("/me/delete", "/me/email")) {
            db.update("update users set totp_last_step=null where email=?", ADMIN);
            post(path, map("password", PASSWORD, "code", owner.code(), "email", "other@example.test"), owner.token()).expect(403);
        }
        var challenge = signIn(ADMIN, LAPTOP).expect(200).body();
        assertTrue(challenge.has("challenge") && !challenge.has("accessToken"));
        db.update("update users set totp_last_step=null where email=?", ADMIN);
        post("/me/second-factor/disable", map("password", PASSWORD, "code", owner.code()), owner.token()).expect(204);
        token(signIn(ADMIN, LAPTOP));
    }

    @Test @Order(12) @DisplayName("The export holds everything about them and nothing about anyone else")
    void exports() {
        var other = signUp("other@example.test").path("accessToken").asString();
        post("/addresses", address("Ada"), access).expect(201);
        post("/addresses", address("Bola"), other).expect(201);
        var data = get("/me/export", access).expect(200);
        assertEquals(MOVED, data.body().path("profile").path("email").asString());
        assertEquals(1, data.body().path("addresses").size());
        for (var hidden : List.of("Bola", "scrypt", "password", "user_id", "totp")) assertFalse(data.text().contains(hidden), hidden + " in " + data.text());
        get("/me/export").expect(401);
    }
    private static Map<String, Object> address(String name) {
        return map("recipientFirstName", name, "recipientLastName", "Obi", "phone", "08031234567", "state", "Lagos", "city", "Lekki", "address", "12 Admiralty Way");
    }

    @Test @Order(13) @DisplayName("Deleting the account erases it but keeps the order, without the link")
    void deletes() {
        db.update("""
                insert into orders(id,user_id,status,customer_name,customer_phone,customer_email,pickup,subtotal_kobo,delivery_fee_kobo,total_kobo,payment_access_token)
                select 'kept-order',id,'paid','Ada Obi','+2348031234567',?,true,100,0,100,'token' from users where email=?
                """, MOVED, MOVED);
        post("/me/delete", Map.of("password", "wrong-password"), access).expect(401);
        post("/me/delete", Map.of("password", PASSWORD), access).expect(204);
        get("/me", access).expect(401);
        signIn(MOVED, LAPTOP).expect(401);
        assertEquals(0, db.queryForObject("select count(*) from users where email=?", Integer.class, MOVED));
        assertEquals("Ada Obi", db.queryForObject("select customer_name from orders where id='kept-order' and user_id is null", String.class));
        assertEquals(1, mails(MOVED, "Your account is deleted"));
    }

    @Test @Order(14) @DisplayName("Google opens a new account without a phone or password, and the same one next time")
    void signsInWithGoogle() {
        var first = post("/auth/google", map("credential", providers.googleToken("g-1", "tola@gmail.com", true, null), "deviceId", LAPTOP)).expect(200).body();
        assertEquals("tola@gmail.com", first.path("user").path("email").asString());
        assertTrue(first.path("user").path("phone").isNull());
        var google = first.path("accessToken").asString();
        assertFalse(get("/me/security", google).expect(200).body().path("hasPassword").asBoolean());
        assertEquals("PASSWORD_NOT_SET", post("/me/delete", Map.of("password", "none"), google).expect(400).body().path("code").asString());
        post("/auth/token", Map.of("email", "tola@gmail.com", "password", "none")).expect(401);
        var again = post("/auth/google", map("credential", providers.googleToken("g-1", "renamed@gmail.com", true, null), "deviceId", LAPTOP)).expect(200).body();
        assertEquals(first.path("user").path("id"), again.path("user").path("id"));
    }

    @Test @Order(15) @DisplayName("Forged, expired, foreign and unconfirmed Google tokens are refused")
    void refusesBadGoogleTokens() {
        for (var bad : List.of("nonsense", providers.googleToken("g-2", "x@gmail.com", false, null), providers.googleToken("g-2", "x@gmail.com", true, "forged"),
                providers.googleToken("g-2", "x@gmail.com", true, "audience"), providers.googleToken("g-2", "x@gmail.com", true, "issuer"),
                providers.googleToken("g-2", "x@gmail.com", true, "expired")))
            post("/auth/google", Map.of("credential", bad)).expect(401);
        assertEquals(0, db.queryForObject("select count(*) from users where email='x@gmail.com'", Integer.class));
    }

    @Test @Order(16) @DisplayName("Google joins an existing account only when it is safe")
    void linksGoogle() {
        // Someone signed up with this address without proving it is theirs, and waits for its owner.
        var squatter = signUp("victim@gmail.com");
        var owner = post("/auth/google", Map.of("credential", providers.googleToken("g-3", "victim@gmail.com", true, null))).expect(200).body();
        assertEquals(squatter.path("user").path("id"), owner.path("user").path("id"));
        get("/me", squatter.path("accessToken").asString()).expect(401);
        signIn("victim@gmail.com", LAPTOP).expect(401);
        assertFalse(get("/me/security", owner.path("accessToken").asString()).expect(200).body().path("hasPassword").asBoolean());

        // A confirmed account keeps its password.
        signUp("bisi@gmail.com");
        db.update("update users set email_verified_at=now() where email='bisi@gmail.com'");
        post("/auth/google", Map.of("credential", providers.googleToken("g-4", "bisi@gmail.com", true, null))).expect(200);
        signIn("bisi@gmail.com", LAPTOP).expect(200);
        assertEquals(1, mails("bisi@gmail.com", "Google sign-in is linked"));

        // Google does not run this mailbox, so its word is not enough.
        post("/auth/google", Map.of("credential", providers.googleToken("g-5", "taken@example.test", true, null))).expect(409);
    }

    @Test @Order(17) @DisplayName("Looking up orders by payment reference and guessing the docs password are both limited")
    void limitsLookups() {
        for (int i = 0; i < 30; i++) assertNotEquals(429, get("/orders/by-reference/GZ-NONE" + i).status());
        get("/orders/by-reference/GZ-NONE").expect(429);
        var basic = Map.of("Authorization", "Basic " + java.util.Base64.getEncoder().encodeToString((ADMIN + ":wrong-password").getBytes()));
        for (int i = 0; i < 30; i++) send("GET", "/docs/openapi.json", null, null, basic).expect(401);
        send("GET", "/docs/openapi.json", null, null, basic).expect(429);
    }
}
