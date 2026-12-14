package com.eventpulse.modules.auth.security;

import com.eventpulse.common.web.ProblemResponseSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Enforces explicit origin/CSRF protection on cookie-authenticated auth endpoints
 * ({@code POST /api/auth/refresh} and {@code POST /api/auth/logout}).
 */
public class CookieOriginValidationFilter extends OncePerRequestFilter {

    private static final Set<String> COOKIE_PROTECTED_PATHS = Set.of(
            "/api/auth/refresh",
            "/api/auth/logout"
    );

    private final Set<String> allowedNormalizedOrigins;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CookieOriginValidationFilter(
            Collection<String> allowedOrigins,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.allowedNormalizedOrigins = allowedOrigins.stream()
                .map(CookieOriginValidationFilter::normalizeOrigin)
                .filter(origin -> origin != null)
                .collect(Collectors.toUnmodifiableSet());
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!HttpMethod.POST.matches(request.getMethod())) {
            return true;
        }
        return !COOKIE_PROTECTED_PATHS.contains(ProblemResponseSupport.stripTrailingSlash(request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if (fetchSite != null && "cross-site".equalsIgnoreCase(fetchSite.trim())) {
            rejectForbiddenOrigin(request, response, "Cross-site requests to cookie-authenticated endpoints are forbidden.");
            return;
        }

        String originHeader = request.getHeader(HttpHeaders.ORIGIN);
        if (originHeader != null && !originHeader.isBlank()) {
            if (!isTrustedOrigin(originHeader, request)) {
                rejectForbiddenOrigin(request, response, "Untrusted Origin header on cookie-authenticated request.");
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        String refererHeader = request.getHeader(HttpHeaders.REFERER);
        if (refererHeader != null && !refererHeader.isBlank() && !isTrustedOrigin(refererHeader, request)) {
            rejectForbiddenOrigin(request, response, "Untrusted Referer header on cookie-authenticated request.");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean isTrustedOrigin(String headerValue, HttpServletRequest request) {
        String normalizedCandidate = normalizeOrigin(headerValue);
        if (normalizedCandidate == null) {
            return false;
        }
        if (allowedNormalizedOrigins.contains(normalizedCandidate)) {
            return true;
        }
        String requestOrigin = buildRequestOrigin(request);
        return requestOrigin != null && requestOrigin.equals(normalizedCandidate);
    }

    private void rejectForbiddenOrigin(
            HttpServletRequest request,
            HttpServletResponse response,
            String detail
    ) throws IOException {
        ProblemResponseSupport.writeProblemResponse(
                request,
                response,
                objectMapper,
                clock,
                HttpStatus.FORBIDDEN,
                "Cross-Origin Request Blocked",
                "origin-forbidden",
                detail
        );
    }

    private static String buildRequestOrigin(HttpServletRequest request) {
        String scheme = request.getScheme();
        String host = request.getServerName();
        if (scheme == null || host == null || host.isBlank()) {
            return null;
        }
        int port = request.getServerPort();
        String rawOrigin = port > 0 ? scheme + "://" + host + ":" + port : scheme + "://" + host;
        return normalizeOrigin(rawOrigin);
    }

    static String normalizeOrigin(String rawUriOrOrigin) {
        if (rawUriOrOrigin == null || rawUriOrOrigin.isBlank() || "null".equalsIgnoreCase(rawUriOrOrigin.trim())) {
            return null;
        }
        try {
            URI uri = URI.create(rawUriOrOrigin.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return null;
            }
            String lowerScheme = scheme.toLowerCase(Locale.ROOT);
            String lowerHost = host.toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            boolean isDefaultPort = (port == -1)
                    || ("http".equals(lowerScheme) && port == 80)
                    || ("https".equals(lowerScheme) && port == 443);
            return isDefaultPort
                    ? lowerScheme + "://" + lowerHost
                    : lowerScheme + "://" + lowerHost + ":" + port;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
