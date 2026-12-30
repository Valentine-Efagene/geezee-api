package com.geezee.api.auth.repository;

import com.geezee.api.persistence.JdbcSupport;
import java.util.List;
import org.springframework.stereotype.Repository;

/** Second factor, sign-in challenges, known browsers and pending email changes. */
@Repository
public class AccountSecurityRepository {
    private final JdbcSupport jdbc;
    public AccountSecurityRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    // --- Second factor ---

    public void storeSecret(String userId, String secret) {
        jdbc.update("update users set totp_secret=?, totp_last_step=null, updated_at=now() where id=? and totp_enabled_at is null", secret, userId);
    }
    public void enable(String userId) {
        jdbc.update("update users set totp_enabled_at=now(), updated_at=now() where id=?", userId);
    }
    public void disable(String userId) {
        jdbc.update("update users set totp_secret=null, totp_enabled_at=null, totp_last_step=null, updated_at=now() where id=?", userId);
        jdbc.update("delete from recovery_codes where user_id=?", userId);
    }
    /** False when this code, or a later one, was used already. */
    public boolean useStep(String userId, long step) {
        return jdbc.update("update users set totp_last_step=? where id=? and (totp_last_step is null or totp_last_step<?)", step, userId, step) == 1;
    }
    public void replaceRecoveryCodes(String userId, List<String> hashes) {
        jdbc.update("delete from recovery_codes where user_id=?", userId);
        for (var hash : hashes) jdbc.update("insert into recovery_codes(user_id,code_hash) values (?,?)", userId, hash);
    }
    public boolean useRecoveryCode(String userId, String hash) {
        return jdbc.update("delete from recovery_codes where user_id=? and code_hash=?", userId, hash) == 1;
    }
    public int recoveryCodesLeft(String userId) {
        return jdbc.scalar("select count(*)::int from recovery_codes where user_id=?", Integer.class, userId);
    }

    // --- Challenges ---

    public void insertChallenge(String id, String userId) {
        jdbc.update("delete from sign_in_challenges where user_id=? and created_at<now()-interval '1 hour'", userId);
        jdbc.update("insert into sign_in_challenges(id,user_id,expires_at) values (?,?,now()+interval '5 minutes')", id, userId);
    }
    /** Counts a try and gives the user, or null once it has expired or had five tries. */
    public String tryChallenge(String id) {
        return jdbc.one("""
                update sign_in_challenges set attempts=attempts+1 where id=? and expires_at>now() and attempts<5 returning user_id
                """, (r, n) -> r.getString(1), id);
    }
    public int recentTries(String userId) {
        return jdbc.scalar("""
                select coalesce(sum(attempts),0)::int from sign_in_challenges where user_id=? and created_at>now()-interval '1 hour'
                """, Integer.class, userId);
    }
    public void deleteChallenge(String id) { jdbc.update("delete from sign_in_challenges where id=?", id); }

    // --- Browsers ---

    /** True the first time this browser is seen for this user. */
    public boolean seeDevice(String userId, String hash) {
        return Boolean.TRUE.equals(jdbc.one("""
                insert into known_devices(user_id,device_hash) values (?,?)
                on conflict (user_id,device_hash) do update set last_seen_at=now() returning xmax=0
                """, (r, n) -> r.getBoolean(1), userId, hash));
    }

    // --- Email change ---

    public void storeEmailChange(String userId, String email, String code) {
        jdbc.update("""
                update users set pending_email=?, pending_email_code=?, pending_email_expires_at=now()+interval '15 minutes',
                  pending_email_attempts=0, updated_at=now() where id=?
                """, email, code, userId);
    }
    /** Counts a try and gives the new address when the code is right. */
    public String confirmEmailChange(String userId, String code) {
        jdbc.update("update users set pending_email_attempts=pending_email_attempts+1 where id=? and pending_email is not null", userId);
        return jdbc.one("""
                select pending_email from users where id=? and pending_email_code=? and pending_email_expires_at>=now()
                  and pending_email_attempts<=5
                """, (r, n) -> r.getString(1), userId, code);
    }
    /** Codes sent to the old address stop working too. */
    public void changeEmail(String userId, String email) {
        jdbc.update("""
                update users set email=?, email_verified_at=now(), pending_email=null, pending_email_code=null, pending_email_expires_at=null,
                  email_verification_code_hash=null, password_reset_code_hash=null, updated_at=now() where id=?
                """, email, userId);
    }
}
