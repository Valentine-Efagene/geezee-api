package com.geezee.api.claude.repository;

import com.geezee.api.claude.domain.ClaudeRows.*;
import com.geezee.api.persistence.JdbcSupport;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class ClaudeRepository {
    private final JdbcSupport jdbc;

    public ClaudeRepository(JdbcSupport jdbc) { this.jdbc = jdbc; }

    public Settings settings() {
        var saved = jdbc.one("select enabled,share_contacts from claude_connector where id='default'",
                (r, n) -> new Settings(r.getBoolean("enabled"), r.getBoolean("share_contacts")));
        return saved == null ? new Settings(false, false) : saved;
    }

    public void save(Settings s) {
        jdbc.update("""
                insert into claude_connector(id,enabled,share_contacts) values ('default',?,?)
                on conflict (id) do update set enabled=excluded.enabled,share_contacts=excluded.share_contacts,updated_at=now()
                """, s.enabled(), s.shareContacts());
    }

    // --- Requests to connect ------------------------------------------------------------------------------------

    public void open(String id, String redirectUri, String challenge, String state, Instant expiresAt) {
        jdbc.update("delete from claude_requests where expires_at<now()-interval '1 day'");
        jdbc.update("insert into claude_requests(id,redirect_uri,code_challenge,state,expires_at) values (?,?,?,?,?)",
                id, redirectUri, challenge, state, Timestamp.from(expiresAt));
    }

    /** Null once it is answered or has expired. */
    public Request waiting(String id) {
        return jdbc.one("select * from claude_requests where id=? and decided_at is null and expires_at>now()", ClaudeRepository::request, id);
    }

    /** False when it was answered already. A null code means no. */
    public boolean decide(String id, String userId, String codeHash, Instant codeExpiresAt) {
        return jdbc.update("""
                update claude_requests set user_id=?,decided_at=now(),code_hash=?,code_expires_at=?
                where id=? and decided_at is null and expires_at>now()
                """, userId, codeHash, codeExpiresAt == null ? null : Timestamp.from(codeExpiresAt), id) == 1;
    }

    public Request lockByCode(String codeHash) {
        return jdbc.one("select * from claude_requests where code_hash=? for update", ClaudeRepository::request, codeHash);
    }

    public void redeemed(String id, String connectionId) {
        jdbc.update("update claude_requests set redeemed_at=now(),connection_id=? where id=?", connectionId, id);
    }

    // --- Connections --------------------------------------------------------------------------------------------

    public void connect(String id, String userId, String client, int sessionVersion, TokenHashes t, Instant expiresAt) {
        jdbc.update("""
                insert into claude_connections(id,user_id,client_name,session_version,access_token_hash,access_expires_at,refresh_token_hash,expires_at)
                values (?,?,?,?,?,?,?,?)
                """, id, userId, client, sessionVersion, t.access(), Timestamp.from(t.accessExpiresAt()), t.refresh(), Timestamp.from(expiresAt));
    }

    public Connection byAccessToken(String hash) {
        return jdbc.one("""
                select * from claude_connections where access_token_hash=? and access_expires_at>now() and expires_at>now() and revoked_at is null
                """, ClaudeRepository::connection, hash);
    }

    /** By its refresh token, or the one before it. */
    public Connection lockByRefreshToken(String hash) {
        return jdbc.one("select * from claude_connections where refresh_token_hash=? or previous_refresh_token_hash=? for update",
                ClaudeRepository::connection, hash, hash);
    }

    public void rotate(String id, TokenHashes t) {
        jdbc.update("""
                update claude_connections set previous_refresh_token_hash=refresh_token_hash,refresh_token_hash=?,access_token_hash=?,
                  access_expires_at=?,refreshed_at=now() where id=?
                """, t.refresh(), t.access(), Timestamp.from(t.accessExpiresAt()), id);
    }

    public void used(String id) { jdbc.update("update claude_connections set last_used_at=now() where id=?", id); }

    public boolean revoke(String id) { return jdbc.update("update claude_connections set revoked_at=now() where id=? and revoked_at is null", id) == 1; }

    /** Newest first. Leaves out those that ended because the owner signed out everywhere or changed their password. */
    public List<Connection> live() {
        return jdbc.rows("""
                select c.* from claude_connections c join users u on u.id=c.user_id and u.session_version=c.session_version and u.role='admin'
                where c.revoked_at is null and c.expires_at>now() order by c.created_at desc,c.id
                """, ClaudeRepository::connection);
    }

    private static Request request(ResultSet r, int n) throws SQLException {
        return new Request(r.getString("id"), r.getString("redirect_uri"), r.getString("code_challenge"), r.getString("state"),
                JdbcSupport.instant(r, "expires_at"), r.getString("user_id"), JdbcSupport.instant(r, "code_expires_at"),
                JdbcSupport.instant(r, "redeemed_at"), r.getString("connection_id"));
    }

    private static Connection connection(ResultSet r, int n) throws SQLException {
        return new Connection(r.getString("id"), r.getString("user_id"), r.getString("client_name"), r.getInt("session_version"),
                JdbcSupport.instant(r, "access_expires_at"), r.getString("refresh_token_hash"), JdbcSupport.instant(r, "refreshed_at"),
                JdbcSupport.instant(r, "created_at"), JdbcSupport.instant(r, "last_used_at"), JdbcSupport.instant(r, "expires_at"),
                JdbcSupport.instant(r, "revoked_at"));
    }
}
