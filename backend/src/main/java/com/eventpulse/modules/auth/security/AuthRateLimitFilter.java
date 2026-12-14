package com.eventpulse.modules.auth.security;

import com.eventpulse.common.web.ProblemResponseSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fixed-window IP rate limiter protecting authentication endpoints.
 *
 * <p><strong>Deployment note:</strong> Counters are maintained in process-local JVM memory with
 * bounded eviction ({@value #HARD_CAP} entries max). Single-instance monolith deployments get full
 * protection; horizontally scaled multi-instance deployments must front the API with a shared
 * edge/Redis rate limiter.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final int CLEANUP_THRESHOLD = 5_000;
    private static final int HARD_CAP = 10_000;
    private static final int OVERFLOW_EVICTION_COUNT = 2_000;

    private static final Set<String> RATE_LIMITED_PATHS = Set.of(
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/refresh"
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
                || !RATE_LIMITED_PATHS.contains(ProblemResponseSupport.stripTrailingSlash(request.getRequestURI()));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String normalizedPath = ProblemResponseSupport.stripTrailingSlash(request.getRequestURI());
        String key = resolveClientIp(request) + ":" + normalizedPath;
        long currentEpochSecond = Instant.now(clock).getEpochSecond();

        pruneIfNeeded(currentEpochSecond, key);

        WindowCounter updated = counters.compute(key, (k, existing) -> {
            if (existing == null || currentEpochSecond - existing.windowStart() >= windowSeconds) {
                return new WindowCounter(currentEpochSecond, 1);
            }
            return new WindowCounter(existing.windowStart(), existing.count() + 1);
        });

        if (updated.count() > maxRequests) {
            long retryAfter = Math.max(1L, windowSeconds - (currentEpochSecond - updated.windowStart()));
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            ProblemResponseSupport.writeProblemResponse(
                    request,
                    response,
                    objectMapper,
                    clock,
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too Many Requests",
                    "rate-limit-exceeded",
                    "Too many authentication attempts. Please try again later."
            );
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void pruneIfNeeded(long currentEpochSecond, String incomingKey) {
        if (counters.size() > CLEANUP_THRESHOLD) {
            counters.entrySet().removeIf(
                    entry -> currentEpochSecond - entry.getValue().windowStart() >= windowSeconds
            );
        }
        if (counters.size() >= HARD_CAP && !counters.containsKey(incomingKey)) {
            List<String> oldestKeys = counters.entrySet().stream()
                    .sorted(Comparator.comparingLong(e -> e.getValue().windowStart()))
                    .limit(OVERFLOW_EVICTION_COUNT)
                    .map(Map.Entry::getKey)
                    .toList();
            oldestKeys.forEach(counters::remove);
        }
    }

    int getTrackedKeyCount() {
        return counters.size();
    }

    private String resolveClientIp(HttpServletRequest request) {
        // Relies on request.getRemoteAddr() rewritten strictly by Tomcat RemoteIpValve for trusted proxies.
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    private record WindowCounter(long windowStart, int count) {
    }
}
