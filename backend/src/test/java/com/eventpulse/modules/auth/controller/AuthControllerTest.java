package com.eventpulse.modules.auth.controller;

import com.eventpulse.common.config.ClockConfig;
import com.eventpulse.common.exception.AccountLockedException;
import com.eventpulse.common.exception.GlobalExceptionHandler;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.dto.AuthResponse;
import com.eventpulse.modules.auth.dto.UserSummaryResponse;
import com.eventpulse.modules.auth.security.AuthRateLimitFilter;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.auth.security.JwtAuthenticationFilter;
import com.eventpulse.modules.auth.security.JwtService;
import com.eventpulse.modules.auth.security.RestAccessDeniedHandler;
import com.eventpulse.modules.auth.security.RestAuthenticationEntryPoint;
import com.eventpulse.modules.auth.security.SecurityConfig;
import com.eventpulse.modules.auth.service.AuthResult;
import com.eventpulse.modules.auth.service.AuthService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({
        ClockConfig.class,
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        AuthRateLimitFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class
})
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @Test
    void registerReturns201AndSetsHttpOnlyRefreshCookie() throws Exception {
        UUID userId = UUID.randomUUID();
        AuthResponse response = new AuthResponse(
                "jwt.access.token",
                "Bearer",
                900,
                new UserSummaryResponse(userId, "Alice Craft", "alice@example.com", Role.USER)
        );
        when(authService.register(any())).thenReturn(new AuthResult(response, "refresh-token-123"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Alice Craft",
                                  "email": "alice@example.com",
                                  "password": "Password123!"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("ep_refresh=refresh-token-123")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Strict")))
                .andExpect(jsonPath("$.accessToken").value("jwt.access.token"))
                .andExpect(jsonPath("$.user.role").value("USER"));
    }

    @Test
    void registerRejectsInvalidPayloadWith400ProblemDetail() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "",
                                  "email": "not-an-email",
                                  "password": "short"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"))
                .andExpect(jsonPath("$.errors.fullName").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void loginReturns401OnBadCredentials() throws Exception {
        when(authService.login(any())).thenThrow(new BadCredentialsException("Invalid email or password."));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void loginReturns423WhenAccountLocked() throws Exception {
        when(authService.login(any())).thenThrow(new AccountLockedException("Account temporarily locked.", 900));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isLocked())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.status").value(423));
    }

    @Test
    void meEndpointRequiresAuthenticationAndReturnsCurrentUser() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), "alice@example.com", "Alice", Role.USER);
        var auth = new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());

        mockMvc.perform(get("/api/auth/me").with(authentication(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void refreshRotatesCookieAndLogoutClearsCookie() throws Exception {
        UUID userId = UUID.randomUUID();
        AuthResponse refreshed = new AuthResponse(
                "new.jwt.token",
                "Bearer",
                900,
                new UserSummaryResponse(userId, "Alice", "alice@example.com", Role.USER)
        );
        when(authService.refresh("old-refresh")).thenReturn(new AuthResult(refreshed, "new-refresh"));

        mockMvc.perform(post("/api/auth/refresh").cookie(new Cookie("ep_refresh", "old-refresh")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("ep_refresh=new-refresh")))
                .andExpect(jsonPath("$.accessToken").value("new.jwt.token"));

        mockMvc.perform(post("/api/auth/logout").cookie(new Cookie("ep_refresh", "new-refresh")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        mockMvc.perform(post("/api/auth/refresh")
                        .header(HttpHeaders.ORIGIN, "https://attacker.example")
                        .cookie(new Cookie("ep_refresh", "new-refresh")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/auth/logout")
                        .header("Sec-Fetch-Site", "cross-site")
                        .cookie(new Cookie("ep_refresh", "new-refresh")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Cross-Origin Request Blocked"));
    }
}
