package com.geezee.api.e2e.accounts;

import static org.junit.jupiter.api.Assertions.*;

import com.geezee.api.e2e.support.ApiE2eTest;
import com.geezee.api.e2e.support.ApiJourney;
import com.geezee.api.e2e.support.FakeProviders;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;

@ApiJourney(title = "Accounts and sessions", purpose = "A shopper signs up, stays signed in, recovers and changes a password, and can never reach the admin API.")
class AccountsE2eTest extends ApiE2eTest {
    private static final String EMAIL = "ada@example.test", NEW_PASSWORD = "another-long-password", LAST_PASSWORD = "third-long-password!";
    private String access, refresh;

    @Test @Order(1) @DisplayName("Sign-up creates a session and a customer role")
    void signsUp() {
        var tokens = signUp(EMAIL);
        access = tokens.path("accessToken").asString();
        refresh = tokens.path("refreshToken").asString();
        var me = get("/me", access).expect(200);
        assertTrue(me.text().contains(EMAIL), me.text());
        assertTrue(me.text().contains("\"role\":\"user\""), me.text());
        assertEquals("+2348031234567", me.body().path("phone").asString());
    }

    @Test @Order(2) @DisplayName("Same email again is refused, whatever its case")
    void refusesDuplicate() {
        post("/auth/sign-up", Map.of("email", "ADA@example.test", "password", PASSWORD, "phone", "08031234567")).expect(409);
    }

    @Test @Order(3) @DisplayName("Short password and malformed email are refused")
    void validates() {
        post("/auth/sign-up", Map.of("email", "new@example.test", "password", "short", "phone", "08031234567")).expect(400);
        post("/auth/sign-up", Map.of("email", "not-an-email", "password", PASSWORD, "phone", "08031234567")).expect(400);
        post("/auth/sign-up", Map.of("email", "nophone@example.test", "password", PASSWORD)).expect(400);
        post("/auth/sign-up", Map.of("email", "badphone@example.test", "password", PASSWORD, "phone", "12345")).expect(400);
    }

    @Test @Order(4) @DisplayName("Wrong password and unknown email give the same 401")
    void hidesWhichPartIsWrong() {
        var wrong = post("/auth/token", Map.of("email", EMAIL, "password", "wrong-password")).expect(401);
        var unknown = post("/auth/token", Map.of("email", "nobody@example.test", "password", PASSWORD)).expect(401);
        assertEquals(wrong.message(), unknown.message());
    }

    @Test @Order(5) @DisplayName("Refresh rotates the token; reusing the old one ends the session")
    void rotatesRefreshTokens() {
        var next = post("/auth/token/refresh", Map.of("refreshToken", refresh)).expect(200).body();
        post("/auth/token/refresh", Map.of("refreshToken", refresh)).expect(401);
        post("/auth/token/refresh", Map.of("refreshToken", next.path("refreshToken").asString())).expect(401);
    }

    @Test @Order(6) @DisplayName("Forgot password emails a code that works once")
    void resetsPassword() {
        post("/auth/forgot-password", Map.of("email", EMAIL)).expect(200);
        var code = db.queryForObject("select password_reset_code_hash from users where email=?", String.class, EMAIL).substring(4);
        assertTrue(providers.mails.stream().anyMatch(m -> m.to().equals(EMAIL) && m.html().contains(code)), "reset email with the code");
        post("/auth/reset-password", Map.of("email", EMAIL, "code", "000000", "password", NEW_PASSWORD)).expect(401);
        post("/auth/reset-password", Map.of("email", EMAIL, "code", code, "password", NEW_PASSWORD)).expect(200);
        post("/auth/reset-password", Map.of("email", EMAIL, "code", code, "password", NEW_PASSWORD)).expect(401);
        clearRateLimits();
        post("/auth/token", Map.of("email", EMAIL, "password", PASSWORD)).expect(401);
        var tokens = post("/auth/token", Map.of("email", EMAIL, "password", NEW_PASSWORD)).expect(200).body();
        access = tokens.path("accessToken").asString();
        refresh = tokens.path("refreshToken").asString();
    }

    @Test @Order(7) @DisplayName("Forgot password does not reveal unknown emails")
    void forgotIsQuiet() { post("/auth/forgot-password", Map.of("email", "nobody@example.test")).expect(200); }

    @Test @Order(8) @DisplayName("Changing the password needs the old one and ends other sessions")
    void changesPassword() {
        post("/auth/change-password", Map.of("previousPassword", "wrong-password", "proposedPassword", LAST_PASSWORD), access).expect(401);
        access = post("/auth/change-password", Map.of("previousPassword", NEW_PASSWORD, "proposedPassword", LAST_PASSWORD), access)
                .expect(200).body().path("tokens").path("accessToken").asString();
        post("/auth/token/refresh", Map.of("refreshToken", refresh)).expect(401);
        post("/auth/token", Map.of("email", EMAIL, "password", LAST_PASSWORD)).expect(200);
    }

    @Test @Order(9) @DisplayName("Signing out revokes the refresh token")
    void signsOut() {
        var tokens = post("/auth/token", Map.of("email", EMAIL, "password", LAST_PASSWORD)).expect(200).body();
        post("/auth/token/revoke", Map.of("refreshToken", tokens.path("refreshToken").asString())).expect(204);
        post("/auth/token/refresh", Map.of("refreshToken", tokens.path("refreshToken").asString())).expect(401);
    }

    @Test @Order(10) @DisplayName("Admin API refuses guests, forged tokens and customers")
    void guardsAdmin() {
        for (var path : List.of("/admin/products", "/admin/dashboard", "/admin/finance/summary", "/admin/settings")) {
            get(path).expect(401);
            get(path, access + "x").expect(401);
            get(path, access).expect(403);
        }
    }

    @Test @Order(11) @DisplayName("Knowing the owner's address is not enough to become admin")
    void adminMustConfirm() {
        clearRateLimits();
        var signedUp = post("/auth/sign-up", Map.of("email", ADMIN, "password", PASSWORD, "phone", "08031234567")).expect(201).body();
        assertTrue(signedUp.path("needsConfirmation").asBoolean(), signedUp.toString());
        assertTrue(signedUp.path("tokens").isMissingNode() || signedUp.path("tokens").isNull(), "no session yet");
        post("/auth/token", Map.of("email", ADMIN, "password", PASSWORD)).expect(401);
        post("/auth/confirm-email", Map.of("email", ADMIN, "code", "000000")).expect(401);
        var tokens = post("/auth/confirm-email", Map.of("email", ADMIN, "code", emailedCode(ADMIN))).expect(200).body();
        get("/admin/dashboard", tokens.path("accessToken").asString()).expect(200);
    }

    @Test @Order(12) @DisplayName("Repeated sign-in attempts on one account are throttled")
    void throttles() {
        clearRateLimits();
        for (int i = 0; i < 5; i++) post("/auth/token", Map.of("email", EMAIL, "password", "wrong-password")).expect(401);
        post("/auth/token", Map.of("email", EMAIL, "password", "wrong-password")).expect(429);
    }

    @Test @Order(13) @DisplayName("Phone is stored in E.164 and can be changed later")
    void updatesPhone() {
        clearRateLimits();
        var tokens = post("/auth/token", Map.of("email", EMAIL, "password", LAST_PASSWORD)).expect(200).body();
        access = tokens.path("accessToken").asString();
        var updated = patch("/me", Map.of("phone", "2348099999999", "name", "Ada Obi"), access).expect(200).body();
        assertEquals("+2348099999999", updated.path("phone").asString());
        assertEquals("Ada Obi", updated.path("name").asString());
        patch("/me", Map.of("phone", "123"), access).expect(400);
    }

    @Test @Order(14) @DisplayName("An older account with no phone can still sign in")
    void existingWithoutPhone() {
        db.update("update users set phone=null where email=?", EMAIL);
        clearRateLimits();
        var tokens = post("/auth/token", Map.of("email", EMAIL, "password", LAST_PASSWORD)).expect(200).body();
        assertTrue(get("/me", tokens.path("accessToken").asString()).expect(200).body().path("phone").isNull());
    }

    @Test @Order(15) @DisplayName("A password known from a leak is turned away at sign-up, reset and change, and nothing is saved")
    void leakedPasswords() {
        clearRateLimits();
        String known = "correct horse battery", safe = "a rarer long password", email = "leaky@example.test";
        providers.leaked.add(FakeProviders.sha1(known));
        providers.leakChecks.clear();
        var signUp = map("email", email, "password", known, "phone", "08031234567");
        var refused = post("/auth/sign-up", signUp).expect(400);
        assertEquals("PASSWORD_BREACHED", refused.body().path("code").asString());
        assertTrue(refused.message().contains("Choose a different one"), refused.message());
        assertEquals(0, db.queryForObject("select count(*) from users where email=?", Integer.class, email));
        assertEquals(List.of(FakeProviders.sha1(known).substring(0, 5)), providers.leakChecks, "only the start of the hash is sent");

        post("/auth/sign-up", with(signUp, "password", "padding-only-password")).expect(201);
        String hash = passwordHash(email);
        post("/auth/forgot-password", Map.of("email", email)).expect(200);
        String code = emailedCode(email);
        assertEquals("PASSWORD_BREACHED", post("/auth/reset-password", map("email", email, "code", code, "password", known)).expect(400).body().path("code").asString());
        assertEquals(hash, passwordHash(email));
        post("/auth/reset-password", map("email", email, "code", code, "password", safe)).expect(200);

        String session = post("/auth/token", Map.of("email", email, "password", safe)).expect(200).body().path("accessToken").asString();
        hash = passwordHash(email);
        assertEquals("PASSWORD_BREACHED", post("/auth/change-password", map("previousPassword", safe, "proposedPassword", known), session)
                .expect(400).body().path("code").asString());
        assertEquals(hash, passwordHash(email));
    }

    @Test @Order(16) @DisplayName("Signing in never checks the password, even one that has since leaked")
    void signInUnchecked() {
        clearRateLimits();
        providers.leaked.add(FakeProviders.sha1("a rarer long password"));
        providers.leakChecks.clear();
        post("/auth/token", Map.of("email", "leaky@example.test", "password", "a rarer long password")).expect(200);
        assertEquals(List.of(), providers.leakChecks);
    }

    @Test @Order(17) @DisplayName("When the leak check is down or slow, the password is accepted")
    void leakCheckDown() {
        clearRateLimits();
        providers.leaked.add(FakeProviders.sha1("correct horse battery"));
        for (var mode : FakeProviders.LeakMode.values()) {
            if (mode == FakeProviders.LeakMode.OK) continue;
            providers.leakMode = mode;
            long start = System.nanoTime();
            post("/auth/sign-up", map("email", mode.name().toLowerCase() + "@example.test", "password", "correct horse battery", "phone", "08031234567")).expect(201);
            assertTrue(System.nanoTime() - start < 3_800_000_000L, "it does not wait for the slow answer");
        }
        providers.leakMode = FakeProviders.LeakMode.OK;
    }

    private String passwordHash(String email) { return db.queryForObject("select password_hash from users where email=?", String.class, email); }
}
