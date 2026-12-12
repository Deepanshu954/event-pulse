package com.eventpulse.modules.auth.controller;

import com.eventpulse.modules.auth.dto.AuthResponse;
import com.eventpulse.modules.auth.dto.LoginRequest;
import com.eventpulse.modules.auth.dto.RegisterRequest;
import com.eventpulse.modules.auth.dto.UserSummaryResponse;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.auth.service.AuthResult;
import com.eventpulse.modules.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication", description = "User registration, JWT login, token refresh, and session management")
public class AuthController {

    private static final String REFRESH_COOKIE_NAME = "ep_refresh";

    private final AuthService authService;
    private final boolean cookieSecure;
    private final long refreshTokenTtlDays;

    public AuthController(
            AuthService authService,
            @Value("${app.cookie.secure:false}") boolean cookieSecure,
            @Value("${app.jwt.refresh-token-ttl-days:7}") long refreshTokenTtlDays
    ) {
        this.authService = authService;
        this.cookieSecure = cookieSecure;
        this.refreshTokenTtlDays = refreshTokenTtlDays;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new attendee account")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthResult result = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(result.rawRefreshToken(), Duration.ofDays(refreshTokenTtlDays)))
                .body(result.response());
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with email and password")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResult result = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(result.rawRefreshToken(), Duration.ofDays(refreshTokenTtlDays)))
                .body(result.response());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh cookie and issue a fresh JWT access token")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken
    ) {
        AuthResult result = authService.refresh(refreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(result.rawRefreshToken(), Duration.ofDays(refreshTokenTtlDays)))
                .body(result.response());
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke refresh token and clear session cookie")
    public ResponseEntity<Void> logout(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String refreshToken
    ) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie("", Duration.ZERO))
                .build();
    }

    @GetMapping("/me")
    @Operation(summary = "Get profile details of currently authenticated user")
    public ResponseEntity<UserSummaryResponse> me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return ResponseEntity.ok(new UserSummaryResponse(
                currentUser.id(),
                currentUser.fullName(),
                currentUser.email(),
                currentUser.role()
        ));
    }

    private String buildRefreshCookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE_NAME, value)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
