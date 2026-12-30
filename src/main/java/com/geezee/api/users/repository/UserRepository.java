package com.geezee.api.users.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.geezee.api.users.domain.User;
import com.geezee.api.users.domain.UserRole;
import org.springframework.jdbc.core.RowMapper;

@Repository
public class UserRepository {
    private final JdbcSupport jdbc;

    public UserRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<User> USER = (row, index) -> new User(row.getString("id"), row.getString("email"),
            row.getString("name"), row.getString("phone"), UserRole.fromValue(row.getString("role")), row.getString("password_hash"),
            JdbcSupport.instant(row, "email_verified_at"), row.getString("email_verification_code_hash"),
            row.getString("password_reset_code_hash"), JdbcSupport.instant(row, "created_at"),
            row.getInt("session_version"), row.getString("totp_secret"), JdbcSupport.instant(row, "totp_enabled_at"), row.getString("google_subject"));

    public User findById(String id) { return jdbc.one("select * from users where id = ?", USER, id); }
    public User findByEmail(String email) { return jdbc.one("select * from users where email = ?", USER, email); }
    public User lockByEmail(String email) { return jdbc.one("select * from users where email=? for update", USER, email); }

    public User lockById(String id) { return jdbc.one("select * from users where id=? for update", USER, id); }
    public User findByGoogle(String subject) { return jdbc.one("select * from users where google_subject=?", USER, subject); }

    public void linkGoogle(String id, String subject) {
        jdbc.update("update users set google_subject=?, updated_at=now() where id=?", subject, id);
    }
    /** Google has shown whose address this is. Any password or second step set before that stops working. */
    public void claimForGoogle(String id) {
        jdbc.update("""
                update users set password_hash=?, email_verified_at=now(), email_verification_code_hash=null,
                  password_reset_code_hash=null, totp_secret=null, totp_enabled_at=null, totp_last_step=null, pending_email=null,
                  pending_email_code=null, updated_at=now() where id=?
                """, User.NO_PASSWORD, id);
        jdbc.update("delete from recovery_codes where user_id=?", id);
    }

    public User insert(String id, String email, String name, String phone, String hash, UserRole role, boolean verified) {
        return jdbc.one("""
                insert into users(id, email, password_hash, name, phone, role, email_verified_at)
                values (?, ?, ?, ?, ?, cast(? as user_role), case when ? then now() end)
                on conflict (email) do nothing returning *
                """, USER, id, email, hash, name, phone, role.value(), verified);
    }

    public User updateProfile(String id, String name, String phone) {
        return jdbc.one("""
                update users set name=?, phone=?, updated_at=now() where id=? returning *
                """, USER, name, phone, id);
    }

    public boolean replacePassword(String hash, String id, String previousHash) {
        return jdbc.update("update users set password_hash=?, updated_at=now() where id=? and password_hash=?",
                hash, id, previousHash) == 1;
    }

    public boolean confirmEmail(String id, String otp) {
        return jdbc.update("""
                update users set email_verified_at=now(), email_verification_code_hash=null,
                  email_verification_expires_at=null, updated_at=now()
                where id=? and email_verified_at is null and email_verification_code_hash=?
                  and email_verification_expires_at >= now()
                """, id, otp) == 1;
    }

    public boolean resetPassword(String hash, String id, String otp) {
        return jdbc.update("""
                update users set password_hash=?, password_reset_code_hash=null, password_reset_expires_at=null,
                    email_verified_at=coalesce(email_verified_at, now()), updated_at=now() where id=? and password_reset_code_hash=? and password_reset_expires_at >= now()
                """, hash, id, otp) == 1;
    }

    public void storeCode(String id, String otp, boolean reset) {
        String field = reset ? "password_reset" : "email_verification";
        jdbc.update("update users set " + field + "_code_hash=?, " + field +
                "_expires_at=now()+ interval '15 minutes', updated_at=now() where id=?", otp, id);
    }
}
