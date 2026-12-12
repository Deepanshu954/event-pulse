package com.eventpulse.modules.auth.security;

import com.eventpulse.modules.auth.domain.Role;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class JwtAuthenticationFilterTest {

    private static final String SECRET =
            "test-jwt-secret-key-must-be-at-least-64-characters-long-for-hs256-signing-2026";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void populatesSecurityContextForValidBearerTokenAndIgnoresMalformedHeader() throws Exception {
        JwtService jwtService = new JwtService(SECRET, 900, Clock.systemUTC());
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService);
        FilterChain chain = mock(FilterChain.class);

        UUID userId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, "admin@eventpulse.dev", "Admin", Role.ADMIN);

        MockHttpServletRequest validRequest = new MockHttpServletRequest("GET", "/api/events");
        validRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        MockHttpServletResponse validResponse = new MockHttpServletResponse();

        filter.doFilter(validRequest, validResponse, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        AuthenticatedUser principal = (AuthenticatedUser) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertThat(principal.id()).isEqualTo(userId);
        assertThat(principal.role()).isEqualTo(Role.ADMIN);

        SecurityContextHolder.clearContext();

        MockHttpServletRequest invalidRequest = new MockHttpServletRequest("GET", "/api/events");
        invalidRequest.addHeader(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token");
        filter.doFilter(invalidRequest, new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(validRequest, validResponse);
    }
}
