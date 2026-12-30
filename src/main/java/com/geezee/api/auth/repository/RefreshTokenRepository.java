package com.geezee.api.auth.repository;

import com.geezee.api.persistence.JdbcSupport;
import org.springframework.stereotype.Repository;
import com.fasterxml.jackson.databind.JsonNode;
import com.geezee.api.auth.domain.RefreshToken;
import com.geezee.api.auth.domain.RefreshToken.Family;
import java.sql.Timestamp;
import java.time.Instant;

@Repository
public class RefreshTokenRepository {
    private final JdbcSupport jdbc;

    public RefreshTokenRepository(JdbcSupport jdbc) {
        this.jdbc = jdbc;
    }


    public void lockUser(String id) {
        jdbc.lock("select pg_advisory_xact_lock(hashtextextended(?, 2))", id);
    }
    public void lockFamily(String id) {
        jdbc.lock("select pg_advisory_xact_lock(hashtextextended(?, 0))", id);
    }
    public void deleteExpired(String userId) {
        jdbc.update("delete from refresh_tokens where user_id=? and family_expires_at<=now()",userId);
    }
    public void markUsed(String id) {
        jdbc.update("update refresh_tokens set used_at = now() where id = ?", id);
    }
    public void revokeUser(String id) {
        jdbc.update("update refresh_tokens set revoked = true where user_id = ?", id);
        jdbc.update("delete from sign_in_challenges where user_id = ?", id);
        jdbc.update("update users set session_version = session_version + 1 where id = ?", id);
    }
    public void revokeFamily(String id) {
        jdbc.update("update refresh_tokens set revoked = true where family_id = ?", id);
    }
    public Family findFamily(String id) {
        return jdbc.one("select user_id,family_id from refresh_tokens where id = ?",
                (r, n) -> new Family(r.getString("user_id"), r.getString("family_id")), id);
    }
    public RefreshToken lockToken(String id) {
        return jdbc.one("""
                select t.*, (t.revoked or exists(select 1 from refresh_tokens f where f.family_id=t.family_id and f.revoked))
                    family_revoked from refresh_tokens t where t.id=? for update
                """, (r, n) -> new RefreshToken(r.getString("id"), r.getString("family_id"), r.getString("user_id"),
                JdbcSupport.instant(r, "expires_at"), JdbcSupport.instant(r, "family_expires_at"),
                JdbcSupport.instant(r, "used_at"), r.getBoolean("family_revoked"), jdbc.readJson(r, "claims")), id);
    }
    public void insert(String id, String family, String userId, Instant now, Instant expiry, Instant familyExpiry, JsonNode claims) {
        jdbc.update("""
                insert into refresh_tokens(id,family_id,user_id,created_at,expires_at,family_expires_at,claims)
                values (?,?,?,?,?,?,cast(? as jsonb))
                """, id, family, userId, Timestamp.from(now), Timestamp.from(expiry), Timestamp.from(familyExpiry),
                claims == null || claims.isNull() ? null : jdbc.writeJson(claims));
    }
}
