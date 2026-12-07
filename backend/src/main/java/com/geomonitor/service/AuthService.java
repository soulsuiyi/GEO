package com.geomonitor.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("mysql")
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final String absentUserHash;

    public AuthService(JdbcClient db, PasswordEncoder passwords, JwtEncoder jwtEncoder, Clock clock) {
        this.db = db;
        this.passwords = passwords;
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.absentUserHash = passwords.encode(randomToken());
    }

    @Transactional
    public Tokens login(String rawLogin, String password, Long enterpriseId) {
        String login = required(rawLogin, 128, "请输入登录账号");
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw unauthorized();
        }
        Account user = db.sql("""
                SELECT id, login_name, password_hash, status, platform_role FROM sys_user WHERE login_name = ?
                """).param(login).query(Account.class).optional().orElse(null);
        boolean matches = passwords.matches(password, user == null ? absentUserHash : user.passwordHash());
        if (!matches || user == null || !"ACTIVE".equals(user.status())) {
            throw unauthorized();
        }
        if (enterpriseId == null && !"PLATFORM_ADMIN".equals(user.platformRole())) {
            enterpriseId = memberships(user.id()).stream().findFirst().map(Membership::id)
                    .orElseThrow(AuthService::forbidden);
        }
        checkScope(user.id(), enterpriseId);
        return issue(user.id(), enterpriseId);
    }

    @Transactional
    public Tokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.length() != 43) {
            throw unauthorized();
        }
        StoredSession session = db.sql("""
                SELECT id, user_id, enterprise_id FROM auth_session
                WHERE refresh_token_hash = ? AND revoked_at IS NULL AND expires_at > ? FOR UPDATE
                """).params(hash(refreshToken), Timestamp.from(clock.instant()))
                .query(StoredSession.class).optional().orElseThrow(AuthService::unauthorized);
        checkScope(session.userId(), session.enterpriseId());
        revoke(session.id());
        return issue(session.userId(), session.enterpriseId());
    }

    @Transactional
    public Tokens switchEnterprise(Jwt jwt, long targetEnterpriseId) {
        Viewer viewer = current(jwt);
        checkScope(viewer.userId(), targetEnterpriseId);
        revoke(viewer.sessionId());
        return issue(viewer.userId(), targetEnterpriseId);
    }

    @Transactional
    public void logout(Jwt jwt) {
        revoke(current(jwt).sessionId());
    }

    public Viewer current(Jwt jwt) {
        if (jwt == null) {
            throw unauthorized();
        }
        long sessionId;
        long userId;
        try {
            sessionId = Long.parseLong(jwt.getId());
            userId = Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            throw unauthorized();
        }
        StoredSession session = db.sql("""
                SELECT id, user_id, enterprise_id FROM auth_session
                WHERE id = ? AND user_id = ? AND revoked_at IS NULL AND expires_at > ?
                """).params(sessionId, userId, Timestamp.from(clock.instant()))
                .query(StoredSession.class).optional().orElseThrow(AuthService::unauthorized);
        String role = checkScope(userId, session.enterpriseId());
        return new Viewer(userId, session.enterpriseId(), role, session.id());
    }

    public List<Membership> memberships(long userId) {
        return db.sql("""
                SELECT e.id, e.name, m.role FROM enterprise_member m
                JOIN enterprise e ON e.id = m.enterprise_id AND e.status = 'ACTIVE'
                WHERE m.user_id = ? AND m.status = 'ACTIVE' ORDER BY e.id
                """).param(userId).query(Membership.class).list();
    }

    private String checkScope(long userId, Long enterpriseId) {
        if (enterpriseId == null) {
            return db.sql("""
                    SELECT platform_role FROM sys_user
                    WHERE id = ? AND status = 'ACTIVE' AND platform_role = 'PLATFORM_ADMIN'
                    """).param(userId).query(String.class).optional().orElseThrow(AuthService::forbidden);
        }
        return db.sql("""
                SELECT m.role FROM enterprise_member m
                JOIN enterprise e ON e.id = m.enterprise_id AND e.status = 'ACTIVE'
                JOIN sys_user u ON u.id = m.user_id AND u.status = 'ACTIVE'
                WHERE m.user_id = ? AND m.enterprise_id = ? AND m.status = 'ACTIVE'
                AND m.role IN ('ENTERPRISE_ADMIN', 'OPERATOR', 'REVIEWER', 'VIEWER')
                """).params(userId, enterpriseId).query(String.class).optional().orElseThrow(AuthService::forbidden);
    }

    private Tokens issue(long userId, Long enterpriseId) {
        String refreshToken = randomToken();
        Instant now = clock.instant();
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO auth_session (user_id, enterprise_id, session_scope, refresh_token_hash, expires_at)
                VALUES (:user, :enterprise, :scope, :hash, :expires)
                """).param("user", userId).param("enterprise", enterpriseId)
                .param("scope", enterpriseId == null ? "PLATFORM" : "ENTERPRISE")
                .param("hash", hash(refreshToken)).param("expires", Timestamp.from(now.plus(7, ChronoUnit.DAYS)))
                .update(key, "id");
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("geo-monitor").subject(Long.toString(userId))
                .id(key.getKey().toString()).issuedAt(now).expiresAt(now.plus(2, ChronoUnit.HOURS)).build();
        return new Tokens(jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue(), refreshToken);
    }

    private void revoke(long id) {
        db.sql("UPDATE auth_session SET revoked_at = UTC_TIMESTAMP(6) WHERE id = ? AND revoked_at IS NULL")
                .param(id).update();
    }

    private static String randomToken() {
        byte[] value = new byte[32];
        RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static byte[] hash(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String required(String value, int max, String message) {
        if (value == null || value.isBlank() || value.strip().length() > max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        return value.strip();
    }

    public static ResponseStatusException forbidden() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "当前账号无权执行此操作");
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号、密码或登录会话无效");
    }

    public record Tokens(String accessToken, String refreshToken) {}
    public record Viewer(long userId, Long enterpriseId, String role, long sessionId) {}
    public record Membership(long id, String name, String role) {}
    private record Account(long id, String loginName, String passwordHash, String status, String platformRole) {}
    private record StoredSession(long id, long userId, Long enterpriseId) {}
}
