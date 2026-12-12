package com.eventpulse.modules.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> RATE_LIMITED_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/register"
    );

    private final int maxRequests;
    private final int windowSeconds;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final Map<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public AuthRateLimitFilter(
            @Value("${app.rate-limit.auth.max-requests:30}") int maxRequests,
            @Value("${app.rate-limit.auth.window-seconds:60}") int windowSeconds,
            Clock clock,
            ObjectMapper objectMapper
    ) {
        this.maxRequests = maxRequests;
        this.windowSeconds = windowSeconds;
        this.clock = clock;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !HttpMethod.POST.matches(request.getMethod())
                || !RATE_LIMITED_PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String key = resolveClientIp(request) + ":" + request.getRequestURI();
        long currentEpochSecond = Instant.now(clock).getEpochSecond();

        if (counters.size() > 5_000) {
            counters.entrySet().removeIf(
                    entry -> currentEpochSecond - entry.getValue().windowStart() >= windowSeconds
            );
        }

        WindowCounter updated = counters.compute(key, (k, existing) -> {
            if (existing == null || currentEpochSecond - existing.windowStart() >= windowSeconds) {
                return new WindowCounter(currentEpochSecond, 1);
            }
            return new WindowCounter(existing.windowStart(), existing.count() + 1);
        });

        if (updated.count() > maxRequests) {
            long retryAfter = Math.max(1L, windowSeconds - (currentEpochSecond - updated.windowStart()));
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setHeader("Retry-After", String.valueOf(retryAfter));

            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many authentication attempts. Please try again later."
            );
            problem.setTitle("Too Many Requests");
            problem.setType(URI.create("https://eventpulse.dev/errors/rate-limit-exceeded"));
            problem.setInstance(URI.create(request.getRequestURI()));
            problem.setProperty("timestamp", Instant.now(clock).toString());
            String traceId = MDC.get("traceId");
            if (traceId != null) {
                problem.setProperty("traceId", traceId);
            }
            objectMapper.writeValue(response.getWriter(), problem);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private String resolveClientIp(HttpServletRequest request) {
        // Rely on request.getRemoteAddr() (rewritten safely only when behind trusted proxies via forward-headers-strategy)
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    private record WindowCounter(long windowStart, int count) {
    }
}
