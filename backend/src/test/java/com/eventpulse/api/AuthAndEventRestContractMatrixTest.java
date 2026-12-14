package com.eventpulse.api;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.AccountLockedException;
import com.eventpulse.common.exception.GlobalExceptionHandler;
import com.eventpulse.modules.auth.controller.AuthController;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.dto.AuthResponse;
import com.eventpulse.modules.auth.dto.UserSummaryResponse;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.auth.service.AuthResult;
import com.eventpulse.modules.auth.service.AuthService;
import com.eventpulse.modules.event.controller.EventController;
import com.eventpulse.modules.event.controller.StringToEventCategoryConverter;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.modules.event.service.EventService;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Auth & Event REST API Validation and Contract Matrix")
class AuthAndEventRestContractMatrixTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
    private static final OffsetDateTime NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);

    private static LocalValidatorFactoryBean validatorFactory;
    private static ObjectMapper strictMapper;
    private static DefaultFormattingConversionService conversionService;

    @BeforeAll
    static void init() {
        validatorFactory = new LocalValidatorFactoryBean();
        validatorFactory.afterPropertiesSet();
        strictMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .configure(DeserializationFeature.ACCEPT_FLOAT_AS_INT, false);
        conversionService = new DefaultFormattingConversionService();
        conversionService.addConverter(new StringToEventCategoryConverter());
    }

    @AfterAll
    static void close() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    private static MockMvc buildAuthMvc(AuthService authService, boolean cookieSecure) {
        AuthController controller = new AuthController(authService, cookieSecure, 7);
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(strictMapper))
                .setValidator(validatorFactory)
                .build();
    }

    private static MockMvc buildEventMvc(EventService eventService) {
        EventController controller = new EventController(eventService);
        AuthenticatedUser adminPrincipal = new AuthenticatedUser(UUID.randomUUID(), "admin@eventpulse.dev", "Admin", Role.ADMIN);
        HandlerMethodArgumentResolver principalResolver = new HandlerMethodArgumentResolver() {
            @Override
            public boolean supportsParameter(MethodParameter parameter) {
                return AuthenticatedUser.class.isAssignableFrom(parameter.getParameterType());
            }

            @Override
            public Object resolveArgument(
                    MethodParameter parameter,
                    ModelAndViewContainer mavContainer,
                    NativeWebRequest webRequest,
                    WebDataBinderFactory binderFactory
            ) {
                return adminPrincipal;
            }
        };
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setCustomArgumentResolvers(principalResolver, new PageableHandlerMethodArgumentResolver())
                .setConversionService(conversionService)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(strictMapper))
                .setValidator(validatorFactory)
                .build();
    }

    static Stream<Arguments> registerRequestValidationMatrix() {
        List<Arguments> cases = new ArrayList<>();
        // Invalid fullName values
        for (String badName : List.of("", "   ", "A", "x".repeat(121))) {
            cases.add(Arguments.of("bad-name-len-" + badName.length(), badName, "valid@eventpulse.dev", "Str0ngPass1!", false, 400));
        }
        // Invalid emails
        for (String badEmail : List.of("", "   ", "plainaddress", "missing@", "@domain.com", "a".repeat(245) + "@example.com")) {
            cases.add(Arguments.of("bad-email-" + Math.abs(badEmail.hashCode()), "Alice Tester", badEmail, "Str0ngPass1!", false, 400));
        }
        // Invalid passwords
        for (String badPw : List.of("", "   ", "1234567", "short7!", "p".repeat(73))) {
            cases.add(Arguments.of("bad-password-len-" + badPw.length(), "Alice Tester", "valid@eventpulse.dev", badPw, false, 400));
        }
        // Boundary valid cases with dev and prod cookie flags
        for (boolean secure : new boolean[]{false, true}) {
            cases.add(Arguments.of("min-boundary-valid-secure=" + secure, "Al", "u@ep.dev", "12345678", secure, 201));
            cases.add(Arguments.of("max-boundary-valid-secure=" + secure, "A".repeat(120), "user+tag@sub.eventpulse.dev", "p".repeat(72), secure, 201));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "register REST validation: {0}")
    @MethodSource("registerRequestValidationMatrix")
    void registerEndpointEnforcesDtoValidationAndCookieSecurityAttributes(
            String label,
            String fullName,
            String email,
            String password,
            boolean cookieSecure,
            int expectedStatus
    ) throws Exception {
        AuthService authService = mock();
        when(authService.register(any())).thenReturn(new AuthResult(
                new AuthResponse("jwt.token.val", "Bearer", 900,
                        new UserSummaryResponse(UUID.randomUUID(), fullName, email, Role.USER)),
                "raw-refresh-token"
        ));

        MockMvc mvc = buildAuthMvc(authService, cookieSecure);
        String body = strictMapper.writeValueAsString(Map.of(
                "fullName", fullName,
                "email", email,
                "password", password
        ));

        var result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is(expectedStatus));

        if (expectedStatus == 201) {
            String setCookie = result.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE);
            assertThat(setCookie)
                    .contains("ep_refresh=raw-refresh-token")
                    .contains("HttpOnly")
                    .contains("SameSite=Strict")
                    .contains("Path=/api/auth");
            if (cookieSecure) {
                assertThat(setCookie).contains("Secure");
            } else {
                assertThat(setCookie).doesNotContain("; Secure");
            }
        } else {
            result.andExpect(jsonPath("$.type").value("https://eventpulse.dev/errors/validation-error"));
        }
    }

    static Stream<Arguments> loginLockoutAndValidationMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (long retryAfter : new long[]{1L, 60L, 900L}) {
            cases.add(Arguments.of("locked-retry-" + retryAfter, "locked@eventpulse.dev", "Pass1234!", retryAfter, 423));
        }
        for (String badEmail : List.of("", "not-email")) {
            cases.add(Arguments.of("bad-email:" + badEmail, badEmail, "Pass1234!", 0L, 400));
        }
        cases.add(Arguments.of("blank-password", "user@eventpulse.dev", "", 0L, 400));
        cases.add(Arguments.of("valid-login", "user@eventpulse.dev", "Pass1234!", 0L, 200));
        return cases.stream();
    }

    @ParameterizedTest(name = "login contract: {0}")
    @MethodSource("loginLockoutAndValidationMatrix")
    void loginEndpointHandlesValidationAnd423LockoutRetryAfterHeader(
            String label,
            String email,
            String password,
            long retryAfterSeconds,
            int expectedStatus
    ) throws Exception {
        AuthService authService = mock();
        if (expectedStatus == 423) {
            when(authService.login(any())).thenThrow(new AccountLockedException("Too many failures", retryAfterSeconds));
        } else if (expectedStatus == 200) {
            when(authService.login(any())).thenReturn(new AuthResult(
                    new AuthResponse("access.jwt", "Bearer", 900,
                            new UserSummaryResponse(UUID.randomUUID(), "User", email, Role.USER)),
                    "refresh-tok"
            ));
        }

        MockMvc mvc = buildAuthMvc(authService, true);
        String body = strictMapper.writeValueAsString(Map.of("email", email, "password", password));

        var res = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is(expectedStatus));

        if (expectedStatus == 423) {
            res.andExpect(header().string(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds)))
                    .andExpect(jsonPath("$.type").value("https://eventpulse.dev/errors/account-locked"));
        }
    }

    private static Map<String, Object> baseValidEventMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("eventCode", "EVT-2027-01");
        m.put("name", "Global Cloud Architecture Summit");
        m.put("description", "Two days of distributed systems talks.");
        m.put("venue", "Bengaluru Exhibition Centre");
        m.put("category", "CONFERENCE");
        m.put("eventDateTime", "2027-06-15T18:00:00Z");
        m.put("ticketPrice", "199.99");
        m.put("seatsAvailable", 150);
        return m;
    }

    static Stream<Arguments> eventDtoValidationMatrix() {
        List<Arguments> cases = new ArrayList<>();
        // Invalid mutations tested on both POST /api/events and PUT /api/events/{id}
        Map<String, Object> badMutations = new LinkedHashMap<>();
        badMutations.put("blank-code", Map.of("eventCode", "  "));
        badMutations.put("short-code-1", Map.of("eventCode", "A"));
        badMutations.put("long-code-41", Map.of("eventCode", "C".repeat(41)));
        badMutations.put("blank-name", Map.of("name", ""));
        badMutations.put("short-name-1", Map.of("name", "X"));
        badMutations.put("long-name-181", Map.of("name", "N".repeat(181)));
        badMutations.put("long-description-2001", Map.of("description", "D".repeat(2001)));
        badMutations.put("blank-venue", Map.of("venue", ""));
        badMutations.put("short-venue-1", Map.of("venue", "V"));
        badMutations.put("long-venue-181", Map.of("venue", "V".repeat(181)));
        badMutations.put("invalid-category", Map.of("category", "UNKNOWN_CAT"));
        badMutations.put("malformed-date", Map.of("eventDateTime", "2027-99-99"));
        badMutations.put("negative-price", Map.of("ticketPrice", -0.01));
        badMutations.put("three-decimal-price", Map.of("ticketPrice", 19.995));
        badMutations.put("too-many-integer-digits-price", Map.of("ticketPrice", new BigDecimal("12345678901.00")));
        badMutations.put("over-max-seats", Map.of("seatsAvailable", 1_000_001));
        badMutations.put("negative-seats", Map.of("seatsAvailable", -1));
        badMutations.put("fractional-seats", Map.of("seatsAvailable", 12.5));

        @SuppressWarnings("unchecked")
        var entries = badMutations.entrySet();
        for (var entry : entries) {
            @SuppressWarnings("unchecked")
            Map<String, Object> patch = (Map<String, Object>) entry.getValue();
            cases.add(Arguments.of("create-" + entry.getKey(), true, patch, 400));
            cases.add(Arguments.of("update-" + entry.getKey(), false, patch, 400));
        }

        // Required/nullable divergences between Create and Update
        cases.add(Arguments.of("create-zero-seats-rejected", true, Map.of("seatsAvailable", 0), 400));
        cases.add(Arguments.of("update-zero-seats-dto-accepted", false, Map.of("seatsAvailable", 0), 200));
        cases.add(Arguments.of("update-null-seats-metadata-only-accepted", false, Map.of("seatsAvailable", "__REMOVE__"), 200));
        cases.add(Arguments.of("create-free-event-price-zero-accepted", true, Map.of("ticketPrice", 0), 201));
        cases.add(Arguments.of("update-lowercase-category-accepted", false, Map.of("category", "workshop"), 200));
        cases.add(Arguments.of("create-max-description-2000-accepted", true, Map.of("description", "D".repeat(2000)), 201));
        cases.add(Arguments.of("create-max-seats-1M-accepted", true, Map.of("seatsAvailable", 1_000_000), 201));
        return cases.stream();
    }

    @ParameterizedTest(name = "event DTO validation: {0}")
    @MethodSource("eventDtoValidationMatrix")
    void eventCreateAndUpdateEndpointsEnforceCompleteDtoValidationMatrix(
            String label,
            boolean isCreate,
            Map<String, Object> patch,
            int expectedStatus
    ) throws Exception {
        EventService eventService = mock();
        UUID eventId = UUID.randomUUID();
        EventResponse stubResponse = new EventResponse(
                eventId, "EVT-2027-01", "Global Cloud Architecture Summit", "Desc",
                "Venue", EventCategory.CONFERENCE, NOW.plusDays(30),
                new BigDecimal("199.99"), 150, 150, false, false, NOW, NOW
        );
        when(eventService.createEvent(any(), any())).thenReturn(stubResponse);
        when(eventService.updateEvent(eq(eventId), any())).thenReturn(stubResponse);

        Map<String, Object> payload = baseValidEventMap();
        for (Map.Entry<String, Object> entry : patch.entrySet()) {
            if ("__REMOVE__".equals(entry.getValue())) {
                payload.remove(entry.getKey());
            } else {
                payload.put(entry.getKey(), entry.getValue());
            }
        }

        MockMvc mvc = buildEventMvc(eventService);
        String json = strictMapper.writeValueAsString(payload);

        var req = isCreate
                ? post("/api/events").contentType(MediaType.APPLICATION_JSON).content(json)
                : put("/api/events/{id}", eventId).contentType(MediaType.APPLICATION_JSON).content(json);

        var res = mvc.perform(req).andExpect(status().is(expectedStatus));
        if (expectedStatus >= 400) {
            res.andExpect(jsonPath("$.status").value(400));
        }
    }

    static Stream<Arguments> addSeatsValidationMatrix() {
        return Stream.of(
                Arguments.of("null-seats", "{}", 400),
                Arguments.of("explicit-null", "{\"seats\": null}", 400),
                Arguments.of("zero", "{\"seats\": 0}", 400),
                Arguments.of("negative", "{\"seats\": -5}", 400),
                Arguments.of("fractional", "{\"seats\": 10.5}", 400),
                Arguments.of("over-max", "{\"seats\": 1000001}", 400),
                Arguments.of("string-value", "{\"seats\": \"five\"}", 400),
                Arguments.of("min-valid-1", "{\"seats\": 1}", 200),
                Arguments.of("mid-valid-50", "{\"seats\": 50}", 200),
                Arguments.of("max-valid-1M", "{\"seats\": 1000000}", 200)
        );
    }

    @ParameterizedTest(name = "add-seats validation: {0}")
    @MethodSource("addSeatsValidationMatrix")
    void addSeatsEndpointValidatesPositiveIntegerBounds(String label, String json, int expectedStatus) throws Exception {
        EventService eventService = mock();
        UUID eventId = UUID.randomUUID();
        when(eventService.addSeats(eq(eventId), any())).thenReturn(new EventResponse(
                eventId, "EVT-1", "Name", "Desc", "Venue", EventCategory.CONCERT,
                NOW.plusDays(10), BigDecimal.TEN, 100, 100, false, false, NOW, NOW
        ));

        MockMvc mvc = buildEventMvc(eventService);
        mvc.perform(post("/api/events/{id}/add-seats", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().is(expectedStatus));
    }

    static Stream<Arguments> searchQueryContractMatrix() {
        List<Arguments> cases = new ArrayList<>();
        // Invalid search parameters -> 400
        cases.add(Arguments.of("bad-category", Map.of("category", "RAVE"), 400, null));
        cases.add(Arguments.of("bad-dateFrom", Map.of("dateFrom", "2025-02-29"), 400, null));
        cases.add(Arguments.of("bad-dateTo", Map.of("dateTo", "not-a-date"), 400, null));
        cases.add(Arguments.of("bad-startDate", Map.of("startDate", "12-15-2026"), 400, null));
        cases.add(Arguments.of("bad-endDate", Map.of("endDate", "2026/12/15"), 400, null));
        cases.add(Arguments.of("bad-minPrice-alpha", Map.of("minPrice", "free"), 400, null));

        // Precedence and normalization -> 200
        cases.add(Arguments.of(
                "dateFrom-overrides-startDate",
                Map.of("dateFrom", "2027-01-01", "startDate", "2027-05-01"),
                200,
                OffsetDateTime.parse("2027-01-01T00:00:00Z")
        ));
        cases.add(Arguments.of(
                "blank-dateFrom-falls-back-to-startDate",
                Map.of("dateFrom", " ", "startDate", "2027-02-01"),
                200,
                OffsetDateTime.parse("2027-02-01T00:00:00Z")
        ));
        for (EventCategory cat : EventCategory.values()) {
            cases.add(Arguments.of(
                    "lowercase-category-" + cat.name(),
                    Map.of("category", cat.name().toLowerCase(), "dateTo", "2027-12-31"),
                    200,
                    null
            ));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "search query param contract: {0}")
    @MethodSource("searchQueryContractMatrix")
    void searchEndpointNormalizesAliasParamsCategoriesAndRejectsInvalidFilters(
            String label,
            Map<String, String> params,
            int expectedStatus,
            OffsetDateTime expectedDateFrom
    ) throws Exception {
        EventService eventService = mock();
        when(eventService.searchUpcomingEvents(any(), any()))
                .thenReturn(PageResponse.from(new PageImpl<>(List.of(), PageRequest.of(0, 12), 0)));

        MockMvc mvc = buildEventMvc(eventService);
        var reqBuilder = get("/api/events/search");
        for (var e : params.entrySet()) {
            reqBuilder.param(e.getKey(), e.getValue());
        }

        mvc.perform(reqBuilder).andExpect(status().is(expectedStatus));

        if (expectedDateFrom != null) {
            ArgumentCaptor<EventSearchCriteria> captor = ArgumentCaptor.forClass(EventSearchCriteria.class);
            verify(eventService).searchUpcomingEvents(captor.capture(), any());
            assertThat(captor.getValue().dateFrom()).isEqualTo(expectedDateFrom);
        }
    }

    static Stream<Arguments> pageResponseMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (int total : new int[]{0, 1, 10, 25}) {
            for (int pageNum : new int[]{0, 1}) {
                int pageSize = 10;
                int offset = pageNum * pageSize;
                int countInPage = Math.max(0, Math.min(pageSize, total - offset));
                List<String> items = new ArrayList<>();
                for (int i = 0; i < countInPage; i++) {
                    items.add("item-" + (offset + i));
                }
                cases.add(Arguments.of(
                        "total=" + total + ",page=" + pageNum,
                        items,
                        PageRequest.of(pageNum, pageSize),
                        total
                ));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "PageResponse mapping: {0}")
    @MethodSource("pageResponseMatrix")
    void pageResponsePreservesPaginationMetadata(
            String label,
            List<String> items,
            PageRequest pageable,
            long totalElements
    ) {
        var springPage = new PageImpl<>(items, pageable, totalElements);
        PageResponse<String> dto = PageResponse.from(springPage);

        assertThat(dto.content()).isEqualTo(items);
        assertThat(dto.page()).isEqualTo(springPage.getNumber());
        assertThat(dto.size()).isEqualTo(springPage.getSize());
        assertThat(dto.totalElements()).isEqualTo(springPage.getTotalElements());
        assertThat(dto.totalPages()).isEqualTo(springPage.getTotalPages());
        assertThat(dto.first()).isEqualTo(springPage.isFirst());
        assertThat(dto.last()).isEqualTo(springPage.isLast());
    }
}
