package com.eventpulse.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class ProblemResponseSupportTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-15T12:00:00Z"), ZoneOffset.UTC);

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL, NULL",
            "'/', '/'",
            "'/api/auth/refresh', '/api/auth/refresh'",
            "'/api/auth/refresh/', '/api/auth/refresh'",
            "'/api/auth/logout/', '/api/auth/logout'"
    })
    void stripsTrailingSlashFromNonRootPaths(String input, String expected) {
        assertThat(ProblemResponseSupport.stripTrailingSlash(input)).isEqualTo(expected);
    }

    @Test
    void writesRfc7807ProblemJsonWithOptionalTraceId() throws Exception {
        MDC.put("traceId", "trace-xyz-123");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/refresh");
        MockHttpServletResponse response = new MockHttpServletResponse();

        ProblemResponseSupport.writeProblemResponse(
                request,
                response,
                new ObjectMapper(),
                FIXED_CLOCK,
                HttpStatus.FORBIDDEN,
                "Cross-Origin Request Blocked",
                "origin-forbidden",
                "Untrusted Origin header."
        );

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(response.getContentAsString())
                .contains("\"type\":\"https://eventpulse.dev/errors/origin-forbidden\"")
                .contains("\"title\":\"Cross-Origin Request Blocked\"")
                .contains("\"detail\":\"Untrusted Origin header.\"")
                .contains("\"traceId\":\"trace-xyz-123\"")
                .contains("\"timestamp\":\"2026-12-15T12:00:00Z\"");
    }
}
