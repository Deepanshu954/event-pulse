package com.eventpulse.modules.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CookieOriginValidationFilterTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
    private final CookieOriginValidationFilter filter = new CookieOriginValidationFilter(
            List.of("http://localhost:5173", "https://app.eventpulse.dev"),
            new ObjectMapper(),
            fixedClock
    );

    @Test
    void blocksCrossSiteFetchMetadataOnRefreshAndLogoutWith403() throws Exception {
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/refresh");
        req.addHeader("Sec-Fetch-Site", "cross-site");
        req.addHeader(HttpHeaders.ORIGIN, "https://app.eventpulse.dev");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString()).contains("Cross-Origin Request Blocked");
        verify(chain, never()).doFilter(req, res);
    }

    @Test
    void blocksUntrustedOriginAndUntrustedRefererOnCookieEndpoints() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest badOrigin = new MockHttpServletRequest("POST", "/api/auth/logout");
        badOrigin.addHeader(HttpHeaders.ORIGIN, "https://evil.example");
        MockHttpServletResponse badOriginRes = new MockHttpServletResponse();
        filter.doFilter(badOrigin, badOriginRes, chain);
        assertThat(badOriginRes.getStatus()).isEqualTo(403);

        MockHttpServletRequest badReferer = new MockHttpServletRequest("POST", "/api/auth/refresh/");
        badReferer.addHeader(HttpHeaders.REFERER, "https://evil.example/csrf.html");
        MockHttpServletResponse badRefererRes = new MockHttpServletResponse();
        filter.doFilter(badReferer, badRefererRes, chain);
        assertThat(badRefererRes.getStatus()).isEqualTo(403);

        verify(chain, never()).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void allowsConfiguredAllowedOriginAndSameOriginRequests() throws Exception {
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest allowed = new MockHttpServletRequest("POST", "/api/auth/refresh");
        allowed.addHeader("Sec-Fetch-Site", "same-site");
        allowed.addHeader(HttpHeaders.ORIGIN, "https://app.eventpulse.dev");
        MockHttpServletResponse allowedRes = new MockHttpServletResponse();
        filter.doFilter(allowed, allowedRes, chain);
        assertThat(allowedRes.getStatus()).isEqualTo(200);

        MockHttpServletRequest sameOrigin = new MockHttpServletRequest("POST", "/api/auth/logout");
        sameOrigin.setScheme("https");
        sameOrigin.setServerName("events.internal");
        sameOrigin.setServerPort(443);
        sameOrigin.addHeader(HttpHeaders.ORIGIN, "https://events.internal");
        MockHttpServletResponse sameOriginRes = new MockHttpServletResponse();
        filter.doFilter(sameOrigin, sameOriginRes, chain);
        assertThat(sameOriginRes.getStatus()).isEqualTo(200);

        verify(chain).doFilter(allowed, allowedRes);
        verify(chain).doFilter(sameOrigin, sameOriginRes);
    }
}
