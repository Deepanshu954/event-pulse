package com.eventpulse.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;

/**
 * Shared RFC 7807 {@link ProblemDetail} construction and Servlet response serialization
 * across filters, security handlers, and global exception handling.
 */
public final class ProblemResponseSupport {

    public static final String ERROR_BASE_URI = "https://eventpulse.dev/errors/";

    private ProblemResponseSupport() {
    }

    public static ProblemDetail buildProblem(
            HttpStatus status,
            String title,
            String errorSlug,
            String detail,
            HttpServletRequest request,
            Clock clock
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create(ERROR_BASE_URI + errorSlug));
        enrichMetadata(problem, request, clock);
        return problem;
    }

    public static void enrichMetadata(ProblemDetail problem, HttpServletRequest request, Clock clock) {
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            problem.setProperty("traceId", traceId);
        }
        problem.setProperty("timestamp", Instant.now(clock).toString());
        if (request != null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
    }

    public static void writeProblemResponse(
            HttpServletRequest request,
            HttpServletResponse response,
            ObjectMapper objectMapper,
            Clock clock,
            HttpStatus status,
            String title,
            String errorSlug,
            String detail
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        ProblemDetail problem = buildProblem(status, title, errorSlug, detail, request, clock);
        objectMapper.writeValue(response.getWriter(), problem);
    }

    public static String stripTrailingSlash(String uri) {
        if (uri == null || uri.length() <= 1) {
            return uri;
        }
        return uri.endsWith("/") ? uri.substring(0, uri.length() - 1) : uri;
    }
}
