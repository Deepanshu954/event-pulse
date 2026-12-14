package com.eventpulse.modules.booking;

import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ForbiddenOperationException;
import com.eventpulse.common.exception.GlobalExceptionHandler;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.auth.security.AuthRateLimitFilter;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.booking.controller.BookingController;
import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.domain.BookingIdempotencyKey;
import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.mapper.BookingMapper;
import com.eventpulse.modules.booking.repository.BookingIdempotencyKeyRepository;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.booking.service.BookingResult;
import com.eventpulse.modules.booking.service.BookingService;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.repository.EventRepository;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Booking Domain, Idempotency, Rate-Limit & API Validation Matrix")
class BookingAndApiContractMatrixTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);
    private static final OffsetDateTime NOW = OffsetDateTime.ofInstant(FIXED_INSTANT, ZoneOffset.UTC);
    private static final Pattern SAFE_REF_PATTERN = Pattern.compile("^BK-\\d{4}-[0-9A-Z]{4,}-?[A-HJ-NP-Z2-9]{0,5}$");

    private static LocalValidatorFactoryBean validatorFactory;
    private static ObjectMapper strictMapper;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = new LocalValidatorFactoryBean();
        validatorFactory.afterPropertiesSet();
        strictMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .configure(DeserializationFeature.ACCEPT_FLOAT_AS_INT, false);
    }

    @AfterAll
    static void tearDownValidator() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    private static User buildUser(UUID id, String email) {
        User u = new User("Test User", email, "$2a$10$hash", Role.USER);
        ReflectionTestUtils.setField(u, "id", id);
        return u;
    }

    private static Event buildEvent(UUID id, OffsetDateTime eventDate, BigDecimal price, int seats) {
        Event e = new Event(
                "CONF-2027", "System Architecture Live", "Keynotes", "Auditorium A",
                EventCategory.CONFERENCE, eventDate, price, seats, UUID.randomUUID()
        );
        ReflectionTestUtils.setField(e, "id", id);
        return e;
    }

    static Stream<Arguments> priceAndTicketSnapshotMatrix() {
        List<Arguments> cases = new ArrayList<>();
        List<BigDecimal> unitPrices = List.of(
                new BigDecimal("0.00"),
                new BigDecimal("0.01"),
                new BigDecimal("19.99"),
                new BigDecimal("149.50"),
                new BigDecimal("499.00"),
                new BigDecimal("1250.75"),
                new BigDecimal("9999.99")
        );
        int[] validTickets = {1, 2, 3, 5, 10, 25, 50};
        for (BigDecimal price : unitPrices) {
            for (int tickets : validTickets) {
                cases.add(Arguments.of(
                        "price=" + price + ",tickets=" + tickets,
                        price,
                        tickets,
                        price.multiply(BigDecimal.valueOf(tickets))
                ));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "price snapshot: {0}")
    @MethodSource("priceAndTicketSnapshotMatrix")
    void bookingComputesExactBigDecimalTotalPriceSnapshot(
            String label,
            BigDecimal unitPrice,
            int tickets,
            BigDecimal expectedTotal
    ) {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        Booking booking = new Booking(
                "BK-2026-0001-ABCDE",
                buildUser(userId, "buyer@eventpulse.dev"),
                buildEvent(eventId, NOW.plusDays(30), unitPrice, 100),
                tickets,
                unitPrice,
                NOW
        );

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getUnitPrice()).isEqualByComparingTo(unitPrice);
        assertThat(booking.getTotalPrice()).isEqualByComparingTo(expectedTotal);
        assertThat(booking.isCancellable(NOW)).isTrue();
    }

    static Stream<Arguments> invalidBookingTicketCounts() {
        return Stream.of(
                Arguments.of("zero", 0),
                Arguments.of("minus-one", -1),
                Arguments.of("minus-ten", -10),
                Arguments.of("min-integer", Integer.MIN_VALUE)
        );
    }

    @ParameterizedTest(name = "booking rejects invalid ticket count: {0}")
    @MethodSource("invalidBookingTicketCounts")
    void bookingConstructorRejectsNonPositiveTicketCounts(String label, int badTickets) {
        User user = buildUser(UUID.randomUUID(), "buyer@eventpulse.dev");
        Event event = buildEvent(UUID.randomUUID(), NOW.plusDays(10), BigDecimal.TEN, 50);

        assertThatThrownBy(() -> new Booking("BK-2026-0001-XYZ23", user, event, badTickets, BigDecimal.TEN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> bookingCancellationStateMatrix() {
        List<Arguments> cases = new ArrayList<>();
        // Pre-cancel state, event started at cancelTime?, event deleted at cancelTime?, same owner?, expectOutcome
        for (boolean sameOwner : new boolean[]{true, false}) {
            for (boolean alreadyCancelled : new boolean[]{false, true}) {
                for (boolean eventStarted : new boolean[]{false, true}) {
                    for (boolean eventDeleted : new boolean[]{false, true}) {
                        String label = String.format("owner=%s,cancelled=%s,started=%s,deleted=%s",
                                sameOwner, alreadyCancelled, eventStarted, eventDeleted);
                        cases.add(Arguments.of(label, sameOwner, alreadyCancelled, eventStarted, eventDeleted));
                    }
                }
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "cancel guard matrix: {0}")
    @MethodSource("bookingCancellationStateMatrix")
    void cancelBookingEnforcesOwnershipScheduleDeletionAndStatusInvariants(
            String label,
            boolean sameOwner,
            boolean alreadyCancelled,
            boolean eventStarted,
            boolean eventDeleted
    ) {
        UUID ownerId = UUID.randomUUID();
        UUID callerId = sameOwner ? ownerId : UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();

        OffsetDateTime eventTime = eventStarted ? NOW.minusMinutes(1) : NOW.plusDays(5);
        User owner = buildUser(ownerId, "owner@eventpulse.dev");
        Event event = buildEvent(eventId, eventTime, new BigDecimal("80.00"), 10);
        event.reserveSeats(4); // 6 available, 4 booked
        Booking booking = new Booking("BK-2026-0009-MNPQR", owner, event, 4, new BigDecimal("80.00"), NOW.minusHours(2));
        ReflectionTestUtils.setField(booking, "id", bookingId);
        if (alreadyCancelled) {
            ReflectionTestUtils.setField(booking, "status", BookingStatus.CANCELLED);
        }
        if (eventDeleted) {
            event.markDeleted(NOW.minusMinutes(10));
        }

        BookingRepository bookingRepo = mock();
        BookingIdempotencyKeyRepository idemRepo = mock();
        EventRepository eventRepo = mock();
        UserRepository userRepo = mock();
        BookingService service = new BookingService(
                bookingRepo, idemRepo, eventRepo, userRepo,
                new BookingMapper(FIXED_CLOCK), FIXED_CLOCK, new SimpleMeterRegistry()
        );

        when(bookingRepo.findWithUserAndEventByIdForUpdate(bookingId)).thenReturn(Optional.of(booking));
        when(eventRepo.findActiveByIdForUpdate(eventId))
                .thenReturn(eventDeleted ? Optional.empty() : Optional.of(event));

        boolean expectSuccess = sameOwner && !alreadyCancelled && !eventStarted && !eventDeleted;
        if (expectSuccess) {
            BookingResponse resp = service.cancelBooking(bookingId, callerId);
            assertThat(resp.status()).isEqualTo(BookingStatus.CANCELLED);
            assertThat(resp.cancellable()).isFalse();
            assertThat(event.getSeatsAvailable()).isEqualTo(10);
        } else {
            Class<? extends Throwable> expectedEx = !sameOwner
                    ? ForbiddenOperationException.class
                    : BusinessConflictException.class;
            assertThatThrownBy(() -> service.cancelBooking(bookingId, callerId))
                    .isInstanceOf(expectedEx);
            assertThat(event.getSeatsAvailable()).isEqualTo(6);
        }
    }

    static Stream<Arguments> idempotencyKeyBehaviorMatrix() {
        List<Arguments> cases = new ArrayList<>();
        // Raw key scenarios: blank -> non-idempotent; valid -> replays or rejects mismatch; >128 -> 400
        for (String blank : new String[]{null, "", "   ", "\t"}) {
            cases.add(Arguments.of("blank-" + (blank == null ? "null" : blank.length()), blank, "NON_IDEMPOTENT"));
        }
        for (String validKey : List.of(
                "k",
                "  trimmed-key-123  ",
                "uuid-550e8400-e29b-41d4-a716-446655440000",
                "x".repeat(64),
                "y".repeat(128),
                " " + "z".repeat(128) + " "
        )) {
            String desc = validKey.trim().length() + "chars";
            cases.add(Arguments.of("fresh-" + desc, validKey, "NEW_BOOKING"));
            cases.add(Arguments.of("replay-exact-" + desc, validKey, "REPLAY_EXACT"));
            cases.add(Arguments.of("mismatch-event-" + desc, validKey, "CONFLICT_EVENT"));
            cases.add(Arguments.of("mismatch-tickets-" + desc, validKey, "CONFLICT_TICKETS"));
        }
        for (int badLen : new int[]{129, 130, 200, 512}) {
            cases.add(Arguments.of("too-long-" + badLen, "k".repeat(badLen), "TOO_LONG"));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "idempotency contract: {0}")
    @MethodSource("idempotencyKeyBehaviorMatrix")
    void bookTicketsIdempotentEnforcesKeyValidationAndReplaySemantics(
            String label,
            String rawKey,
            String scenario
    ) {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID otherEventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();

        User user = buildUser(userId, "idem@eventpulse.dev");
        Event event = buildEvent(eventId, NOW.plusDays(15), new BigDecimal("50.00"), 20);
        Booking existingBooking = new Booking("BK-2026-000A-BCD23", user, event, 3, new BigDecimal("50.00"), NOW);
        ReflectionTestUtils.setField(existingBooking, "id", bookingId);

        BookingRepository bookingRepo = mock();
        BookingIdempotencyKeyRepository idemRepo = mock();
        EventRepository eventRepo = mock();
        UserRepository userRepo = mock();
        BookingService service = new BookingService(
                bookingRepo, idemRepo, eventRepo, userRepo,
                new BookingMapper(FIXED_CLOCK), FIXED_CLOCK, new SimpleMeterRegistry()
        );

        String trimmed = rawKey == null ? null : rawKey.trim();

        switch (scenario) {
            case "NON_IDEMPOTENT" -> {
                when(eventRepo.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(event));
                when(bookingRepo.nextBookingSequence()).thenReturn(1L);
                when(userRepo.getReferenceById(userId)).thenReturn(user);
                when(bookingRepo.save(any())).thenAnswer(inv -> {
                    Booking b = inv.getArgument(0);
                    ReflectionTestUtils.setField(b, "id", UUID.randomUUID());
                    return b;
                });
                BookingResult res = service.bookTicketsIdempotent(eventId, userId, new BookTicketsRequest(3), rawKey);
                assertThat(res.replayed()).isFalse();
                verify(idemRepo, never()).save(any());
            }
            case "NEW_BOOKING" -> {
                when(idemRepo.findWithBookingByUserIdAndIdempotencyKey(userId, trimmed)).thenReturn(Optional.empty());
                when(eventRepo.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(event));
                when(bookingRepo.nextBookingSequence()).thenReturn(42L);
                when(userRepo.getReferenceById(userId)).thenReturn(user);
                when(bookingRepo.save(any())).thenAnswer(inv -> {
                    Booking b = inv.getArgument(0);
                    ReflectionTestUtils.setField(b, "id", UUID.randomUUID());
                    return b;
                });
                BookingResult res = service.bookTicketsIdempotent(eventId, userId, new BookTicketsRequest(3), rawKey);
                assertThat(res.replayed()).isFalse();
                verify(idemRepo).save(any(BookingIdempotencyKey.class));
            }
            case "REPLAY_EXACT" -> {
                BookingIdempotencyKey record = new BookingIdempotencyKey(
                        userId, trimmed, eventId, 3, existingBooking, NOW.minusMinutes(1), NOW.plusHours(23)
                );
                when(idemRepo.findWithBookingByUserIdAndIdempotencyKey(userId, trimmed)).thenReturn(Optional.of(record));
                BookingResult res = service.bookTicketsIdempotent(eventId, userId, new BookTicketsRequest(3), rawKey);
                assertThat(res.replayed()).isTrue();
                assertThat(res.booking().id()).isEqualTo(bookingId);
                verify(eventRepo, never()).findActiveByIdForUpdate(any());
            }
            case "CONFLICT_EVENT" -> {
                BookingIdempotencyKey record = new BookingIdempotencyKey(
                        userId, trimmed, eventId, 3, existingBooking, NOW.minusMinutes(1), NOW.plusHours(23)
                );
                when(idemRepo.findWithBookingByUserIdAndIdempotencyKey(userId, trimmed)).thenReturn(Optional.of(record));
                assertThatThrownBy(() -> service.bookTicketsIdempotent(otherEventId, userId, new BookTicketsRequest(3), rawKey))
                        .isInstanceOf(BusinessConflictException.class);
            }
            case "CONFLICT_TICKETS" -> {
                BookingIdempotencyKey record = new BookingIdempotencyKey(
                        userId, trimmed, eventId, 3, existingBooking, NOW.minusMinutes(1), NOW.plusHours(23)
                );
                when(idemRepo.findWithBookingByUserIdAndIdempotencyKey(userId, trimmed)).thenReturn(Optional.of(record));
                assertThatThrownBy(() -> service.bookTicketsIdempotent(eventId, userId, new BookTicketsRequest(4), rawKey))
                        .isInstanceOf(BusinessConflictException.class);
            }
            case "TOO_LONG" -> assertThatThrownBy(() ->
                    service.bookTicketsIdempotent(eventId, userId, new BookTicketsRequest(1), rawKey)
            ).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("128");
            default -> throw new AssertionError("Unknown scenario: " + scenario);
        }
    }

    static Stream<Arguments> bookingReferenceSequenceMatrix() {
        List<Arguments> cases = new ArrayList<>();
        long[] sequences = {
                0L, 1L, 35L, 36L, 1295L, 1296L, 46_655L, 46_656L,
                1_679_615L, 1_679_616L, 10_000_000L, 100_000_000L,
                999_999_999L, 5_000_000_000L
        };
        for (int year : new int[]{2026, 2027, 2030}) {
            for (long seq : sequences) {
                cases.add(Arguments.of("year=" + year + ",seq=" + seq, year, seq));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "booking reference format: {0}")
    @MethodSource("bookingReferenceSequenceMatrix")
    void bookingReferenceFitsSchemaLengthAndUsesSequenceAcrossMagnitudes(String label, int year, long seqValue) {
        Instant yearInstant = OffsetDateTime.of(year, 5, 1, 12, 0, 0, 0, ZoneOffset.UTC).toInstant();
        Clock yearClock = Clock.fixed(yearInstant, ZoneOffset.UTC);

        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        User user = buildUser(userId, "seq@eventpulse.dev");
        Event event = buildEvent(
                eventId,
                OffsetDateTime.of(year, 10, 1, 18, 0, 0, 0, ZoneOffset.UTC),
                BigDecimal.TEN,
                100
        );

        BookingRepository bookingRepo = mock();
        BookingIdempotencyKeyRepository idemRepo = mock();
        EventRepository eventRepo = mock();
        UserRepository userRepo = mock();
        BookingService service = new BookingService(
                bookingRepo, idemRepo, eventRepo, userRepo,
                new BookingMapper(yearClock), yearClock, new SimpleMeterRegistry()
        );

        when(eventRepo.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(event));
        when(bookingRepo.nextBookingSequence()).thenReturn(seqValue);
        when(userRepo.getReferenceById(userId)).thenReturn(user);
        when(bookingRepo.save(any())).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", UUID.randomUUID());
            return b;
        });

        BookingResponse resp = service.bookTickets(eventId, userId, new BookTicketsRequest(1));
        assertThat(resp.bookingReference())
                .startsWith("BK-" + year + "-")
                .hasSizeBetween(18, 24)
                .matches(SAFE_REF_PATTERN);
    }

    static Stream<Arguments> rateLimitFilterMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (int limit : new int[]{1, 3, 5}) {
            for (String path : List.of(
                    "/api/auth/login", "/api/auth/login/",
                    "/api/auth/register", "/api/auth/refresh", "/api/auth/refresh/"
            )) {
                cases.add(Arguments.of("enforced-POST-" + path + "-limit-" + limit, "POST", path, limit, true));
            }
        }
        for (String method : List.of("GET", "PUT", "DELETE")) {
            cases.add(Arguments.of("bypass-method-" + method + "-/api/auth/login", method, "/api/auth/login", 1, false));
        }
        for (String unthrottledPath : List.of("/api/auth/logout", "/api/events", "/api/bookings/me")) {
            cases.add(Arguments.of("bypass-path-POST-" + unthrottledPath, "POST", unthrottledPath, 1, false));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "rate limiter matrix: {0}")
    @MethodSource("rateLimitFilterMatrix")
    void authRateLimitFilterEnforcesPerIpWindowIgnoresSpoofedForwardHeadersAndResetsOnRollover(
            String label,
            String method,
            String path,
            int maxRequests,
            boolean shouldRateLimit
    ) throws Exception {
        AtomicLong epochMillis = new AtomicLong(FIXED_INSTANT.toEpochMilli());
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return Instant.ofEpochMilli(epochMillis.get());
            }
        };

        AuthRateLimitFilter filter = new AuthRateLimitFilter(maxRequests, 60, mutableClock, strictMapper);

        for (int attempt = 1; attempt <= maxRequests + 2; attempt++) {
            MockHttpServletRequest req = new MockHttpServletRequest(method, path);
            req.setRemoteAddr("198.51.100.10");
            // Rotating spoofed X-Forwarded-For must NOT bypass rate limiter per direct remoteAddr
            req.addHeader("X-Forwarded-For", "203.0.113." + attempt);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());

            boolean expectedBlocked = shouldRateLimit && attempt > maxRequests;
            assertThat(res.getStatus()).isEqualTo(expectedBlocked ? 429 : 200);
            if (expectedBlocked) {
                assertThat(res.getHeader("Retry-After")).isEqualTo("60");
                assertThat(res.getContentAsString()).contains("https://eventpulse.dev/errors/rate-limit-exceeded");
            }
        }

        if (shouldRateLimit) {
            // Different real remoteAddr retains independent budget
            MockHttpServletRequest otherIpReq = new MockHttpServletRequest(method, path);
            otherIpReq.setRemoteAddr("198.51.100.99");
            MockHttpServletResponse otherIpRes = new MockHttpServletResponse();
            filter.doFilter(otherIpReq, otherIpRes, new MockFilterChain());
            assertThat(otherIpRes.getStatus()).isEqualTo(200);

            // Advancing clock by exact window (60s) resets window counter
            epochMillis.addAndGet(60_000L);
            MockHttpServletRequest afterWindowReq = new MockHttpServletRequest(method, path);
            afterWindowReq.setRemoteAddr("198.51.100.10");
            MockHttpServletResponse afterWindowRes = new MockHttpServletResponse();
            filter.doFilter(afterWindowReq, afterWindowRes, new MockFilterChain());
            assertThat(afterWindowRes.getStatus()).isEqualTo(200);
        }
    }

    static Stream<Arguments> restBookingValidationMatrix() {
        UUID validEventId = UUID.randomUUID();
        List<Arguments> cases = new ArrayList<>();
        List<String> badPayloads = List.of(
                "{}",
                "{\"tickets\": null}",
                "{\"tickets\": 0}",
                "{\"tickets\": -1}",
                "{\"tickets\": -9999}",
                "{\"tickets\": 0.5}",
                "{\"tickets\": 1.5}",
                "{\"tickets\": 2.0}",
                "{\"tickets\": \"two\"}",
                "{\"tickets\": \"2px\"}",
                "{\"tickets\": \"abc\"}",
                "{\"tickets\": true}",
                "{\"tickets\": []}",
                "{\"tickets\": 999999999999999999999}",
                "not-json",
                ""
        );
        for (String payload : badPayloads) {
            String tag = payload.isEmpty() ? "<empty>" : payload;
            cases.add(Arguments.of("bad-body:" + tag, validEventId.toString(), payload, null, 400));
        }

        for (String badUuid : List.of("123", "not-a-uuid", "0000-0000")) {
            cases.add(Arguments.of("bad-uuid:" + badUuid, badUuid, "{\"tickets\": 1}", null, 400));
        }

        cases.add(Arguments.of("resource-not-found-404", validEventId.toString(), "{\"tickets\": 1}", "missing-event", 404));
        cases.add(Arguments.of("conflict-409", validEventId.toString(), "{\"tickets\": 1}", "conflict", 409));
        cases.add(Arguments.of("idempotency-too-long-400", validEventId.toString(), "{\"tickets\": 1}", "too-long", 400));
        cases.add(Arguments.of("fresh-booking-201", validEventId.toString(), "{\"tickets\": 2}", "new", 201));
        cases.add(Arguments.of("replayed-booking-200", validEventId.toString(), "{\"tickets\": 2}", "replay", 200));
        return cases.stream();
    }

    @ParameterizedTest(name = "booking API contract: {0}")
    @MethodSource("restBookingValidationMatrix")
    void bookingControllerContractHandlesValidationTypeMismatchAndStatusMapping(
            String label,
            String eventIdSegment,
            String jsonBody,
            String serviceMode,
            int expectedStatus
    ) throws Exception {
        BookingService bookingService = mock();
        BookingController controller = new BookingController(bookingService);

        AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), "api@eventpulse.dev", "API User", Role.USER);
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
                return principal;
            }
        };

        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(FIXED_CLOCK))
                .setCustomArgumentResolvers(principalResolver)
                .setMessageConverters(new MappingJackson2HttpMessageConverter(strictMapper))
                .setValidator(validatorFactory)
                .build();

        if ("missing-event".equals(serviceMode)) {
            when(bookingService.bookTicketsIdempotent(any(), any(), any(), any()))
                    .thenThrow(new ResourceNotFoundException("Event not found."));
        } else if ("conflict".equals(serviceMode)) {
            when(bookingService.bookTicketsIdempotent(any(), any(), any(), any()))
                    .thenThrow(new BusinessConflictException("Only 0 seat(s) remaining."));
        } else if ("too-long".equals(serviceMode)) {
            when(bookingService.bookTicketsIdempotent(any(), any(), any(), any()))
                    .thenThrow(new IllegalArgumentException("Idempotency-Key header must not exceed 128 characters."));
        } else if ("new".equals(serviceMode) || "replay".equals(serviceMode)) {
            BookingResponse response = new BookingResponse(
                    UUID.randomUUID(), "BK-2026-0001-XYZ23", UUID.fromString(eventIdSegment),
                    "EVT-1", "Test Event", "Hall A", EventCategory.CONCERT,
                    NOW.plusDays(10), false, 2, new BigDecimal("50.00"), new BigDecimal("100.00"),
                    BookingStatus.CONFIRMED, NOW, null, true
            );
            when(bookingService.bookTicketsIdempotent(any(), any(), any(), any()))
                    .thenReturn(new BookingResult(response, "replay".equals(serviceMode)));
        }

        var result = mvc.perform(post("/api/events/{id}/book", eventIdSegment)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "idem-" + label.hashCode())
                        .content(jsonBody))
                .andExpect(status().is(expectedStatus));

        if (expectedStatus >= 400) {
            result.andExpect(jsonPath("$.status").value(expectedStatus))
                    .andExpect(jsonPath("$.type").exists());
        } else if ("replay".equals(serviceMode)) {
            result.andExpect(header().string("X-Idempotency-Replayed", "true"))
                    .andExpect(jsonPath("$.bookingReference").value("BK-2026-0001-XYZ23"));
        } else {
            result.andExpect(header().doesNotExist("X-Idempotency-Replayed"))
                    .andExpect(jsonPath("$.bookingReference").value("BK-2026-0001-XYZ23"));
        }
    }
}
