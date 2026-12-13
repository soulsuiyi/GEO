package com.geomonitor.security.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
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

import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.PlatformRole;
import com.geomonitor.common.enums.RecordStatus;
import com.geomonitor.security.dto.AuthTokens;
import com.geomonitor.security.entity.AuthSession;
import com.geomonitor.security.entity.UserAccount;
import com.geomonitor.security.repository.AuthRepository;
import com.geomonitor.tenant.dto.MembershipResponse;

@Service
@Profile("mysql")
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final AuthRepository repository;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final String absentUserHash;

    public AuthService(AuthRepository repository, PasswordEncoder passwords, JwtEncoder jwtEncoder, Clock clock) {
        this.repository = repository;
        this.passwords = passwords;
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.absentUserHash = passwords.encode(randomToken());
    }

    @Transactional
    public AuthTokens login(String rawLogin, String password, Long enterpriseId) {
        String login = required(rawLogin, 128, "请输入登录账号");
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw unauthorized();
        }
        // 未找到账号时仍执行密码校验，减少通过响应时间推断账号是否存在的机会。
        UserAccount user = repository.findAccount(login).orElse(null);
        boolean matches = passwords.matches(password, user == null ? absentUserHash : user.passwordHash());
        if (!matches || user == null || !RecordStatus.ACTIVE.name().equals(user.status())) {
            throw unauthorized();
        }
        if (enterpriseId == null && !PlatformRole.PLATFORM_ADMIN.name().equals(user.platformRole())) {
            enterpriseId = memberships(user.id()).stream().findFirst().map(MembershipResponse::id)
                    .orElseThrow(AuthService::forbidden);
        }
        checkScope(user.id(), enterpriseId);
        return issue(user.id(), enterpriseId);
    }

    @Transactional
    public AuthTokens refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.length() != 43) {
            throw unauthorized();
        }
        // 在同一事务内锁定并轮换会话，防止并发刷新重复使用同一令牌。
        AuthSession session = repository.lockSessionByRefreshToken(hash(refreshToken), LocalDateTime.now(clock.withZone(BusinessTime.OFFSET))).orElseThrow(AuthService::unauthorized);
        checkScope(session.userId(), session.enterpriseId());
        revoke(session.id());
        return issue(session.userId(), session.enterpriseId());
    }

    @Transactional
    public AuthTokens switchEnterprise(Jwt jwt, long targetEnterpriseId) {
        Viewer viewer = current(jwt);
        // 验证目标企业的成员资格后再轮换会话，旧企业会话随即失效。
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
        // JWT 只提供用户和会话标识；企业归属、角色和账号状态以数据库为准。
        AuthSession session = repository.findSession(sessionId, userId, LocalDateTime.now(clock.withZone(BusinessTime.OFFSET))).orElseThrow(AuthService::unauthorized);
        String role = checkScope(userId, session.enterpriseId());
        return new Viewer(userId, session.enterpriseId(), role, session.id());
    }

    public List<MembershipResponse> memberships(long userId) {
        return repository.memberships(userId).stream().map(MembershipResponse::from).toList();
    }

    private String checkScope(long userId, Long enterpriseId) {
        if (enterpriseId == null) {
            return repository.platformRole(userId).orElseThrow(AuthService::forbidden);
        }
        return repository.enterpriseRole(userId, enterpriseId).orElseThrow(AuthService::forbidden);
    }

    private AuthTokens issue(long userId, Long enterpriseId) {
        String refreshToken = randomToken();
        Instant now = clock.instant();
        // 数据库只保存刷新令牌的哈希，原始令牌随登录或刷新响应交给客户端。
        long sessionId = repository.insertSession(userId, enterpriseId, hash(refreshToken), LocalDateTime.ofInstant(now.plus(7, ChronoUnit.DAYS), BusinessTime.OFFSET));
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("geo-monitor").subject(Long.toString(userId))
                .id(Long.toString(sessionId)).issuedAt(now).expiresAt(now.plus(2, ChronoUnit.HOURS)).build();
        return new AuthTokens(jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue(), refreshToken);
    }

    private void revoke(long id) {
        repository.revokeSession(id);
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

    public record Viewer(long userId, Long enterpriseId, String role, long sessionId) {}
}
