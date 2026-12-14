package com.eventpulse.modules.event;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.modules.event.controller.FlexibleDateTimeParser;
import com.eventpulse.modules.event.controller.StringToEventCategoryConverter;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.CreateEventRequest;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.modules.event.mapper.EventMapper;
import com.eventpulse.modules.event.repository.EventRepository;
import com.eventpulse.modules.event.repository.EventSpecifications;
import com.eventpulse.modules.event.service.EventService;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Event Domain, Category, Schedule & Search Matrix")
class EventAndSearchMatrixTest {

    private static final OffsetDateTime FUTURE_START = OffsetDateTime.parse("2027-06-15T18:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-15T12:00:00Z"), ZoneOffset.UTC);

    private static Event sampleEvent(int initialSeats, BigDecimal price, OffsetDateTime dateTime) {
        return new Event(
                "evt-100",
                "Spring Cloud Summit",
                "Architecture conference",
                "Bangalore Convention Center",
                EventCategory.CONFERENCE,
                dateTime,
                price,
                initialSeats,
                UUID.randomUUID()
        );
    }

    static Stream<Arguments> capacityTransitionMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (int initial : new int[]{1, 10, 50, 200}) {
            for (int r1 : new int[]{1, Math.min(initial, 5), initial}) {
                int remainingAfterR1 = initial - r1;
                cases.add(Arguments.of("reserve-" + r1 + "-of-" + initial, initial, r1, 0, 0, remainingAfterR1, initial));
                if (r1 >= 1) {
                    cases.add(Arguments.of("reserve-" + r1 + "-release-1-of-" + initial, initial, r1, 1, 0, remainingAfterR1 + 1, initial));
                }
                cases.add(Arguments.of("reserve-" + r1 + "-add-25-of-" + initial, initial, r1, 0, 25, remainingAfterR1 + 25, initial + 25));
                cases.add(Arguments.of("reserve-" + r1 + "-release-" + r1 + "-add-5-of-" + initial, initial, r1, r1, 5, initial + 5, initial + 5));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "capacity invariant: {0}")
    @MethodSource("capacityTransitionMatrix")
    void eventMaintainsCapacityInvariantsAcrossMutationSequences(
            String label,
            int initialSeats,
            int reserveCount,
            int releaseCount,
            int addCount,
            int expectedAvailable,
            int expectedTotal
    ) {
        Event event = sampleEvent(initialSeats, new BigDecimal("499.00"), FUTURE_START);
        event.reserveSeats(reserveCount);
        if (releaseCount > 0) {
            event.releaseSeats(releaseCount);
        }
        if (addCount > 0) {
            event.addSeats(addCount);
        }

        assertThat(event.getSeatsAvailable()).isEqualTo(expectedAvailable);
        assertThat(event.getTotalSeats()).isEqualTo(expectedTotal);
        assertThat(event.getBookedSeatsCount()).isEqualTo(expectedTotal - expectedAvailable);
        assertThat(event.getBookedSeatsCount()).isBetween(0, expectedTotal);
    }

    static Stream<Arguments> invalidInventoryMutationMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (int badCount : new int[]{Integer.MIN_VALUE, -100, -1, 0}) {
            cases.add(Arguments.of("reserve-invalid-" + badCount, "reserve", 10, 0, badCount, IllegalArgumentException.class));
            cases.add(Arguments.of("release-invalid-" + badCount, "release", 10, 5, badCount, IllegalArgumentException.class));
            cases.add(Arguments.of("add-invalid-" + badCount, "add", 10, 0, badCount, IllegalArgumentException.class));
        }
        for (int oversell : new int[]{11, 15, 100}) {
            cases.add(Arguments.of("oversell-unbooked-" + oversell, "reserve", 10, 0, oversell, BusinessConflictException.class));
        }
        for (int overRelease : new int[]{6, 10, 50}) {
            cases.add(Arguments.of("over-release-" + overRelease, "release", 10, 5, overRelease, BusinessConflictException.class));
        }
        cases.add(Arguments.of("release-overflow-maxint", "release", 10, 0, Integer.MAX_VALUE, IllegalArgumentException.class));
        cases.add(Arguments.of("add-overflow-maxint", "add", 10, 0, Integer.MAX_VALUE, IllegalArgumentException.class));
        return cases.stream();
    }

    @ParameterizedTest(name = "invalid inventory op rejected: {0}")
    @MethodSource("invalidInventoryMutationMatrix")
    void eventRejectsInvalidInventoryMutations(
            String label,
            String operation,
            int initialSeats,
            int preBookedSeats,
            int operand,
            Class<? extends Throwable> expectedException
    ) {
        Event event = sampleEvent(initialSeats, BigDecimal.TEN, FUTURE_START);
        if (preBookedSeats > 0) {
            event.reserveSeats(preBookedSeats);
        }

        assertThatThrownBy(() -> {
            switch (operation) {
                case "reserve" -> event.reserveSeats(operand);
                case "release" -> event.releaseSeats(operand);
                case "add" -> event.addSeats(operand);
                default -> throw new AssertionError("Unknown op: " + operation);
            }
        }).isInstanceOf(expectedException);
    }

    static Stream<Arguments> resetUnbookedCapacityMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (int newCap : new int[]{0, 1, 50, 500}) {
            cases.add(Arguments.of("unbooked-reset-to-" + newCap, 25, 0, 0, newCap, true));
            cases.add(Arguments.of("booked-5-then-released-5-reset-to-" + newCap, 25, 5, 5, newCap, true));
            cases.add(Arguments.of("active-booking-1-blocks-reset-to-" + newCap, 25, 1, 0, newCap, false));
            cases.add(Arguments.of("active-booking-25-blocks-reset-to-" + newCap, 25, 25, 0, newCap, false));
        }
        cases.add(Arguments.of("negative-new-capacity", 25, 0, 0, -1, false));
        cases.add(Arguments.of("negative-min-int-capacity", 25, 0, 0, Integer.MIN_VALUE, false));
        return cases.stream();
    }

    @ParameterizedTest(name = "reset unbooked capacity: {0}")
    @MethodSource("resetUnbookedCapacityMatrix")
    void eventEnforcesUnbookedInvariantOnResetCapacity(
            String label,
            int initialSeats,
            int booked,
            int released,
            int newCapacity,
            boolean shouldSucceed
    ) {
        Event event = sampleEvent(initialSeats, new BigDecimal("25.00"), FUTURE_START);
        if (booked > 0) {
            event.reserveSeats(booked);
        }
        if (released > 0) {
            event.releaseSeats(released);
        }

        if (shouldSucceed) {
            event.resetUnbookedCapacity(newCapacity);
            assertThat(event.getTotalSeats()).isEqualTo(newCapacity);
            assertThat(event.getSeatsAvailable()).isEqualTo(newCapacity);
        } else {
            Class<? extends Throwable> expectedType = newCapacity < 0
                    ? IllegalArgumentException.class
                    : BusinessConflictException.class;
            int prevTotal = event.getTotalSeats();
            int prevAvail = event.getSeatsAvailable();
            assertThatThrownBy(() -> event.resetUnbookedCapacity(newCapacity))
                    .isInstanceOf(expectedType);
            assertThat(event.getTotalSeats()).isEqualTo(prevTotal);
            assertThat(event.getSeatsAvailable()).isEqualTo(prevAvail);
        }
    }

    static Stream<Arguments> codePriceAndLifecycleCases() {
        List<Arguments> cases = new ArrayList<>();
        for (String code : List.of("a1", " evt-2026 ", "spring_conf", "TECH-FEST-99")) {
            cases.add(Arguments.of("normalize-" + code.trim(), code, true));
        }
        for (String badCode : new String[]{null, "", "   ", "\t\n"}) {
            cases.add(Arguments.of("reject-blank-" + (badCode == null ? "null" : badCode.length()), badCode, false));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "code normalization: {0}")
    @MethodSource("codePriceAndLifecycleCases")
    void eventNormalizesCodesAndEnforcesLifecycleBoundaries(String label, String rawCode, boolean expectedValid) {
        if (!expectedValid) {
            assertThatThrownBy(() -> Event.normalizeCode(rawCode))
                    .isInstanceOf(IllegalArgumentException.class);
            return;
        }

        String normalized = Event.normalizeCode(rawCode);
        assertThat(normalized).isEqualTo(rawCode.trim().toUpperCase());

        Event event = new Event(
                rawCode, "Name", "  Desc  ", " Venue ", EventCategory.WORKSHOP,
                FUTURE_START, new BigDecimal("0.00"), 10, UUID.randomUUID()
        );
        assertThat(event.getEventCode()).isEqualTo(normalized);
        assertThat(event.hasStarted(FUTURE_START.minusNanos(1))).isFalse();
        assertThat(event.hasStarted(FUTURE_START)).isTrue();
        assertThat(event.hasStarted(FUTURE_START.plusSeconds(1))).isTrue();

        OffsetDateTime deleteAt1 = FUTURE_START.minusDays(2);
        OffsetDateTime deleteAt2 = FUTURE_START.minusDays(1);
        event.markDeleted(deleteAt1);
        event.markDeleted(deleteAt2);
        assertThat(event.isDeleted()).isTrue();
        assertThat(event.getDeletedAt()).isEqualTo(deleteAt1);
    }

    static Stream<Arguments> negativePriceCases() {
        return Stream.of(
                Arguments.of("null-price", null),
                Arguments.of("minus-one-cent", new BigDecimal("-0.01")),
                Arguments.of("minus-hundred", new BigDecimal("-100.00"))
        );
    }

    @ParameterizedTest(name = "rejects invalid price: {0}")
    @MethodSource("negativePriceCases")
    void eventRejectsNullOrNegativeTicketPrices(String label, BigDecimal badPrice) {
        assertThatThrownBy(() -> sampleEvent(10, badPrice, FUTURE_START))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> categoryParsingCases() {
        List<Arguments> cases = new ArrayList<>();
        for (EventCategory category : EventCategory.values()) {
            cases.add(Arguments.of("upper-" + category.name(), category.name(), category));
            cases.add(Arguments.of("lower-" + category.name(), category.name().toLowerCase(), category));
            cases.add(Arguments.of("padded-mixed-" + category.name(), "  " + category.name().substring(0, 3).toLowerCase() + category.name().substring(3) + " \t", category));
        }
        cases.add(Arguments.of("null", null, null));
        cases.add(Arguments.of("empty", "", null));
        cases.add(Arguments.of("whitespace", "   ", null));
        for (String unknown : List.of("MUSIC", "CONCERTS", "STAGE", "TECH", "123", "ALL")) {
            cases.add(Arguments.of("invalid-" + unknown, unknown, EventCategory.OTHER)); // placeholder sentinel replaced by assertion branch
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "category conversion: {0}")
    @MethodSource("categoryParsingCases")
    void categoryAndSpringConverterHandleCasingWhitespaceAndInvalidValues(
            String label,
            String rawInput,
            EventCategory expectedCategory
    ) {
        StringToEventCategoryConverter converter = new StringToEventCategoryConverter();
        if (label.startsWith("invalid-")) {
            assertThatThrownBy(() -> EventCategory.fromString(rawInput))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Invalid category");
            assertThatThrownBy(() -> converter.convert(rawInput))
                    .isInstanceOf(IllegalArgumentException.class);
        } else {
            assertThat(EventCategory.fromString(rawInput)).isEqualTo(expectedCategory);
            assertThat(converter.convert(rawInput)).isEqualTo(expectedCategory);
        }
    }

    static Stream<Arguments> validDateTimeParsingCases() {
        List<Arguments> cases = new ArrayList<>();
        cases.add(Arguments.of("null-start", null, false, null));
        cases.add(Arguments.of("blank-end", "   ", true, null));

        // ISO OffsetDateTime strings keep exact timestamp regardless of endOfDay flag
        List<String> isoTimestamps = List.of(
                "2026-12-15T00:00:00Z",
                "2026-12-15T23:59:59.999999Z",
                "2026-12-15T18:30:00+05:30",
                "2026-12-15T12:00:00-07:00",
                "2024-02-29T23:59:59Z",
                "2027-01-01T00:00:00.123+00:00"
        );
        for (String iso : isoTimestamps) {
            OffsetDateTime parsed = OffsetDateTime.parse(iso);
            cases.add(Arguments.of("iso-start-" + iso, " " + iso + " ", false, parsed));
            cases.add(Arguments.of("iso-end-" + iso, iso, true, parsed));
        }

        // Date-only strings map to UTC start-of-day or microsecond end-of-day
        List<String> dates = List.of(
                "2024-02-29", "2026-01-01", "2026-06-30", "2026-12-15",
                "2026-12-31", "2027-02-28", "2028-02-29", "2030-09-09"
        );
        for (String d : dates) {
            cases.add(Arguments.of("date-start-" + d, d, false, OffsetDateTime.parse(d + "T00:00:00Z")));
            cases.add(Arguments.of("date-end-" + d, " " + d + " ", true, OffsetDateTime.parse(d + "T23:59:59.999999Z")));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "valid datetime parse: {0}")
    @MethodSource("validDateTimeParsingCases")
    void flexibleDateTimeParserParsesIsoAndDateOnlyBoundaries(
            String label,
            String raw,
            boolean endOfDay,
            OffsetDateTime expected
    ) {
        assertThat(FlexibleDateTimeParser.parse(raw, endOfDay)).isEqualTo(expected);
    }

    static Stream<Arguments> invalidDateTimeStrings() {
        List<Arguments> cases = new ArrayList<>();
        for (String bad : List.of(
                "2025-02-29", // non-leap year
                "2026-04-31", // April has 30 days
                "2026-13-01", // month 13
                "2026-00-10", // month 0
                "15-12-2026", // wrong order
                "2026/12/15", // slash delimiter
                "2026-12-15T10:00:00", // missing timezone offset
                "2026-12-15 10:00:00Z", // missing T separator
                "tomorrow",
                "20261215"
        )) {
            cases.add(Arguments.of("start-" + bad, bad, false));
            cases.add(Arguments.of("end-" + bad, bad, true));
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "invalid datetime rejected: {0}")
    @MethodSource("invalidDateTimeStrings")
    void flexibleDateTimeParserRejectsMalformedDateStrings(String label, String raw, boolean endOfDay) {
        assertThatThrownBy(() -> FlexibleDateTimeParser.parse(raw, endOfDay))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid date/time format");
    }

    static Stream<Arguments> escapedLikePatternCases() {
        return Stream.of(
                Arguments.of("plain-text", "Spring Summit", "%spring summit%"),
                Arguments.of("trimmed-mixed-case", "  Jazz_Night  ", "%jazz\\_night%"),
                Arguments.of("percent-wildcard", "100% Live", "%100\\% live%"),
                Arguments.of("underscore-wildcard", "dev_conf_2026", "%dev\\_conf\\_2026%"),
                Arguments.of("backslash-escape", "A\\B\\C", "%a\\\\b\\\\c%"),
                Arguments.of("combined-specials", "50%_OFF\\Promo", "%50\\%\\_off\\\\promo%"),
                Arguments.of("leading-trailing-wildcards", "%_test_%", "%\\%\\_test\\_\\%%"),
                Arguments.of("unicode-text", "Café München 🎉", "%café münchen 🎉%")
        );
    }

    @ParameterizedTest(name = "LIKE wildcard escape: {0}")
    @MethodSource("escapedLikePatternCases")
    void eventSpecificationsEscapeLikeWildcardsConsistently(
            String label,
            String rawQuery,
            String expectedPattern
    ) {
        Specification<Event> spec = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(rawQuery, rawQuery, null, null, null, null, null),
                OffsetDateTime.now(FIXED_CLOCK)
        );

        Root<Event> root = Mockito.mock();
        CriteriaQuery<?> query = Mockito.mock();
        CriteriaBuilder cb = Mockito.mock();
        Path<Object> pathObj = Mockito.mock();
        Path<String> namePath = Mockito.mock();
        Path<String> venuePath = Mockito.mock();
        Path<OffsetDateTime> datePath = Mockito.mock();
        Expression<String> lowerName = Mockito.mock();
        Expression<String> lowerVenue = Mockito.mock();
        Predicate predicate = Mockito.mock();

        when(root.get("deletedAt")).thenReturn(pathObj);
        when(root.<OffsetDateTime>get("eventDateTime")).thenReturn(datePath);
        when(root.<String>get("name")).thenReturn(namePath);
        when(root.<String>get("venue")).thenReturn(venuePath);
        when(cb.lower(namePath)).thenReturn(lowerName);
        when(cb.lower(venuePath)).thenReturn(lowerVenue);
        when(cb.isNull(any())).thenReturn(predicate);
        when(cb.greaterThan(any(), any(OffsetDateTime.class))).thenReturn(predicate);
        when(cb.like(any(), any(String.class), anyChar())).thenReturn(predicate);
        when(cb.and(any(Predicate[].class))).thenReturn(predicate);

        spec.toPredicate(root, query, cb);

        verify(cb).like(eq(lowerName), eq(expectedPattern), eq('\\'));
        verify(cb).like(eq(lowerVenue), eq(expectedPattern), eq('\\'));
    }

    static Stream<Arguments> searchRangeValidationCases() {
        OffsetDateTime t1 = OffsetDateTime.parse("2027-01-10T10:00:00Z");
        OffsetDateTime t2 = OffsetDateTime.parse("2027-01-10T10:00:01Z");
        BigDecimal p1 = new BigDecimal("50.00");
        BigDecimal p2 = new BigDecimal("50.01");

        return Stream.of(
                Arguments.of("valid-null-criteria", null, true),
                Arguments.of("valid-equal-dates", new EventSearchCriteria(null, null, null, t1, t1, null, null), true),
                Arguments.of("valid-ordered-dates", new EventSearchCriteria(null, null, null, t1, t2, null, null), true),
                Arguments.of("invalid-dateFrom-1ns-after-dateTo", new EventSearchCriteria(null, null, null, t1.plusNanos(1), t1, null, null), false),
                Arguments.of("invalid-dateFrom-1day-after-dateTo", new EventSearchCriteria(null, null, null, t1.plusDays(1), t1, null, null), false),
                Arguments.of("valid-equal-prices", new EventSearchCriteria(null, null, null, null, null, p1, p1), true),
                Arguments.of("valid-ordered-prices", new EventSearchCriteria(null, null, null, null, null, p1, p2), true),
                Arguments.of("invalid-minPrice-above-maxPrice", new EventSearchCriteria(null, null, null, null, null, p2, p1), false)
        );
    }

    @ParameterizedTest(name = "search criteria range validation: {0}")
    @MethodSource("searchRangeValidationCases")
    void eventServiceValidatesSearchRanges(
            String label,
            EventSearchCriteria criteria,
            boolean shouldSucceed
    ) {
        EventRepository repo = Mockito.mock();
        EventService service = new EventService(repo, new EventMapper(FIXED_CLOCK), FIXED_CLOCK);
        Pageable pageable = PageRequest.of(0, 10);

        if (shouldSucceed) {
            when(repo.findAll(Mockito.<Specification<Event>>any(), eq(pageable))).thenReturn(Page.empty(pageable));
            PageResponse<?> page = service.searchUpcomingEvents(criteria, pageable);
            assertThat(page.content()).isEmpty();
        } else {
            assertThatThrownBy(() -> service.searchUpcomingEvents(criteria, pageable))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    static Stream<Arguments> eventScheduleMutationGuardCases() {
        OffsetDateTime now = OffsetDateTime.now(FIXED_CLOCK);
        return Stream.of(
                Arguments.of("create-past", true, FUTURE_START, now.minusSeconds(1), false),
                Arguments.of("create-exact-now", true, FUTURE_START, now, false),
                Arguments.of("create-1s-future", true, FUTURE_START, now.plusSeconds(1), true),
                Arguments.of("update-upcoming-to-past", false, now.plusDays(5), now.minusMinutes(1), false),
                Arguments.of("update-upcoming-to-now", false, now.plusDays(5), now, false),
                Arguments.of("update-upcoming-to-future", false, now.plusDays(5), now.plusDays(10), true),
                Arguments.of("update-already-started-metadata-only", false, now.minusHours(2), now.minusHours(2), true)
        );
    }

    @ParameterizedTest(name = "schedule guard: {0}")
    @MethodSource("eventScheduleMutationGuardCases")
    void eventServiceEnforcesScheduleFutureInvariants(
            String label,
            boolean isCreate,
            OffsetDateTime existingDateTime,
            OffsetDateTime targetDateTime,
            boolean shouldSucceed
    ) {
        EventRepository repo = Mockito.mock();
        EventService service = new EventService(repo, new EventMapper(FIXED_CLOCK), FIXED_CLOCK);
        UUID adminId = UUID.randomUUID();

        if (isCreate) {
            CreateEventRequest req = new CreateEventRequest(
                    "CODE-1", "Name", "Desc", "Venue", EventCategory.CONCERT,
                    targetDateTime, BigDecimal.TEN, 10
            );
            when(repo.existsActiveByEventCode("CODE-1")).thenReturn(false);
            when(repo.save(any(Event.class))).thenAnswer(inv -> inv.getArgument(0));
            if (shouldSucceed) {
                assertThat(service.createEvent(req, adminId).eventCode()).isEqualTo("CODE-1");
            } else {
                assertThatThrownBy(() -> service.createEvent(req, adminId))
                        .isInstanceOf(BusinessConflictException.class);
            }
        } else {
            UUID eventId = UUID.randomUUID();
            Event existing = sampleEvent(20, BigDecimal.TEN, existingDateTime);
            when(repo.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(existing));
            when(repo.existsActiveByEventCodeAndIdNot("EVT-100", eventId)).thenReturn(false);

            UpdateEventRequest req = new UpdateEventRequest(
                    "evt-100", "Updated Name", "Desc", "Venue", EventCategory.CONFERENCE,
                    targetDateTime, BigDecimal.TEN, null
            );
            if (shouldSucceed) {
                assertThat(service.updateEvent(eventId, req).name()).isEqualTo("Updated Name");
            } else {
                assertThatThrownBy(() -> service.updateEvent(eventId, req))
                        .isInstanceOf(BusinessConflictException.class);
            }
        }
    }
}
