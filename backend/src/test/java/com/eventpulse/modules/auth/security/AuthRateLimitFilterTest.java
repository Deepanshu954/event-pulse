package com.eventpulse.modules.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AuthRateLimitFilterTest {

    @Test
    void blocksRequestsBeyondLimitOnAuthEndpointsWith429AndRetryAfter() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        AuthRateLimitFilter filter = new AuthRateLimitFilter(2, 60, clock, new ObjectMapper());
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/auth/login");
        blockedReq.setRemoteAddr("10.0.0.1");
        // Spoofed X-Forwarded-For must not bypass remoteAddr rate limiting
        blockedReq.addHeader("X-Forwarded-For", "192.0.2.99");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, chain);

        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getHeader("Retry-After")).isEqualTo("60");
        assertThat(blockedRes.getContentAsString()).contains("Too Many Requests");
        verify(chain, times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void enforcesHardCapEvictionAndRateLimitsRefreshWithNormalizedPath() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        AuthRateLimitFilter filter = new AuthRateLimitFilter(1, 60, clock, new ObjectMapper());
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 10_050; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/refresh/");
            req.setRemoteAddr("198.51.100." + (i % 250) + ":" + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertThat(res.getStatus()).isEqualTo(200);
        }

        assertThat(filter.getTrackedKeyCount()).isLessThanOrEqualTo(10_000);

        MockHttpServletRequest secondRefreshSameIp = new MockHttpServletRequest("POST", "/api/auth/refresh");
        secondRefreshSameIp.setRemoteAddr("198.51.100.49:10049");
        MockHttpServletResponse throttled = new MockHttpServletResponse();
        filter.doFilter(secondRefreshSameIp, throttled, chain);
        assertThat(throttled.getStatus()).isEqualTo(429);
    }
}
