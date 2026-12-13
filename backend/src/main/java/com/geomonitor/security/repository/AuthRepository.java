package com.geomonitor.security.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.security.entity.AuthSession;
import com.geomonitor.security.entity.UserAccount;
import com.geomonitor.tenant.repository.projection.MembershipRow;

@Repository
@Profile("mysql")
public class AuthRepository {
    private final JdbcClient db;

    public AuthRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<UserAccount> findAccount(String login) {
        return db.sql("""
                SELECT id, login_name, password_hash, status, platform_role FROM sys_user WHERE login_name = ?
                """).param(login).query(UserAccount.class).optional();
    }

    public Optional<AuthSession> lockSessionByRefreshToken(byte[] refreshTokenHash, LocalDateTime now) {
        return db.sql("""
                SELECT id, user_id, enterprise_id FROM auth_session
                WHERE refresh_token_hash = ? AND revoked_at IS NULL AND expires_at > ? FOR UPDATE
                """).params(refreshTokenHash, now)
                .query(AuthSession.class).optional();
    }

    public Optional<AuthSession> findSession(long sessionId, long userId, LocalDateTime now) {
        return db.sql("""
                SELECT id, user_id, enterprise_id FROM auth_session
                WHERE id = ? AND user_id = ? AND revoked_at IS NULL AND expires_at > ?
                """).params(sessionId, userId, now)
                .query(AuthSession.class).optional();
    }

    public List<MembershipRow> memberships(long userId) {
        return db.sql("""
                SELECT e.id, e.name, m.role FROM enterprise_member m
                JOIN enterprise e ON e.id = m.enterprise_id AND e.status = 'ACTIVE'
                WHERE m.user_id = ? AND m.status = 'ACTIVE' ORDER BY e.id
                """).param(userId).query(MembershipRow.class).list();
    }

    public Optional<String> platformRole(long userId) {
        return db.sql("""
                    SELECT platform_role FROM sys_user
                    WHERE id = ? AND status = 'ACTIVE' AND platform_role = 'PLATFORM_ADMIN'
                    """).param(userId).query(String.class).optional();
    }

    public Optional<String> enterpriseRole(long userId, long enterpriseId) {
        return db.sql("""
                SELECT m.role FROM enterprise_member m
                JOIN enterprise e ON e.id = m.enterprise_id AND e.status = 'ACTIVE'
                JOIN sys_user u ON u.id = m.user_id AND u.status = 'ACTIVE'
                WHERE m.user_id = ? AND m.enterprise_id = ? AND m.status = 'ACTIVE'
                AND m.role IN ('ENTERPRISE_ADMIN', 'OPERATOR', 'REVIEWER', 'VIEWER')
                """).params(userId, enterpriseId).query(String.class).optional();
    }

    public long insertSession(long userId, Long enterpriseId, byte[] refreshTokenHash, LocalDateTime expiresAt) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO auth_session (user_id, enterprise_id, session_scope, refresh_token_hash, expires_at)
                VALUES (:user, :enterprise, :scope, :hash, :expires)
                """).param("user", userId).param("enterprise", enterpriseId)
                .param("scope", enterpriseId == null ? "PLATFORM" : "ENTERPRISE")
                .param("hash", refreshTokenHash).param("expires", expiresAt)
                .update(key, "id");
        return key.getKey().longValue();
    }

    public void revokeSession(long id) {
        db.sql("UPDATE auth_session SET revoked_at = CURRENT_TIMESTAMP(6) WHERE id = ? AND revoked_at IS NULL")
                .param(id).update();
    }
}
