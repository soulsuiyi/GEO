package com.geomonitor.controller;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.geomonitor.service.AuthService;

@RestController
@RequestMapping("/api/v1/auth")
@Profile("mysql")
public class AuthController {
    private static final String REFRESH_COOKIE = "geo_refresh";
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, String>> login(@RequestBody Login input, HttpServletRequest request) {
        return tokenResponse(auth.login(input.loginName(), input.password(), input.enterpriseId()), request);
    }

    @PostMapping(value = "/refresh", headers = "X-GEO-Refresh=1")
    public ResponseEntity<Map<String, String>> refresh(@CookieValue(value = REFRESH_COOKIE, required = false) String token,
                                                       HttpServletRequest request) {
        return tokenResponse(auth.refresh(token), request);
    }

    @PostMapping("/switch-enterprise")
    public ResponseEntity<Map<String, String>> switchEnterprise(@AuthenticationPrincipal Jwt jwt,
            @RequestBody EnterpriseChoice input, HttpServletRequest request) {
        return tokenResponse(auth.switchEnterprise(jwt, input.enterpriseId()), request);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        auth.logout(jwt);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE,
                cookie("", Duration.ZERO, request).toString()).build();
    }

    @GetMapping("/me")
    public ProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
        var viewer = auth.current(jwt);
        return new ProfileResponse(viewer.userId(), viewer.enterpriseId(), viewer.role(), auth.memberships(viewer.userId()));
    }

    private ResponseEntity<Map<String, String>> tokenResponse(AuthService.Tokens tokens, HttpServletRequest request) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, cookie(tokens.refreshToken(), Duration.ofDays(7), request).toString())
                .body(Map.of("accessToken", tokens.accessToken()));
    }

    private ResponseCookie cookie(String value, Duration age, HttpServletRequest request) {
        return ResponseCookie.from(REFRESH_COOKIE, value).httpOnly(true).secure(request.isSecure())
                .sameSite("Strict").path("/api/v1/auth").maxAge(age).build();
    }

    public record Login(String loginName, String password, Long enterpriseId) {}
    public record EnterpriseChoice(long enterpriseId) {}
    public record ProfileResponse(long userId, Long enterpriseId, String role, List<AuthService.Membership> memberships) {}
}
