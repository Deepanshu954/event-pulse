package com.eventpulse.modules.event.repository;

import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class EventSearchRepositoryIT {

    @Autowired
    private EventRepository eventRepository;

    private OffsetDateTime baseNow;

    @BeforeEach
    void seedEvents() {
        eventRepository.deleteAll();
        baseNow = OffsetDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneOffset.UTC);

        Event pastEvent = new Event("EVT-PAST", "Old Jazz", null, "Mumbai", EventCategory.CONCERT,
                baseNow.minusDays(2), new BigDecimal("40.00"), 50, null);
        Event deletedEvent = new Event("EVT-DEL", "Ghost Rock", null, "Delhi", EventCategory.CONCERT,
                baseNow.plusDays(3), new BigDecimal("50.00"), 50, null);
        deletedEvent.markDeleted(baseNow);

        Event concertCheap = new Event("EVT-CON-1", "Indie Symphony", null, "Phoenix Arena", EventCategory.CONCERT,
                baseNow.plusDays(5), new BigDecimal("45.00"), 120, null);
        Event concertPricey = new Event("EVT-CON-2", "Rock Stadium Tour", null, "National Stadium", EventCategory.CONCERT,
                baseNow.plusDays(20), new BigDecimal("199.00"), 300, null);
        Event techConf = new Event("EVT-TECH-1", "Java Craft Summit", null, "Bengaluru Expo", EventCategory.CONFERENCE,
                baseNow.plusDays(10), new BigDecimal("99.00"), 200, null);

        eventRepository.save(pastEvent);
        eventRepository.save(deletedEvent);
        eventRepository.save(concertCheap);
        eventRepository.save(concertPricey);
        eventRepository.save(techConf);
    }

    @Test
    void listsOnlyUpcomingNonDeletedEvents() {
        Page<Event> upcoming = eventRepository.findAllUpcoming(
                baseNow, PageRequest.of(0, 10, Sort.by("eventDateTime").ascending())
        );

        assertThat(upcoming.getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-CON-1", "EVT-TECH-1", "EVT-CON-2");
    }

    @Test
    void filtersUpcomingEventsByNameVenueCategoryDateAndPriceRange() {
        var byCategoryAndPrice = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(
                        null, null, EventCategory.CONCERT, null, null,
                        new BigDecimal("40.00"), new BigDecimal("100.00")
                ),
                baseNow
        );

        Page<Event> results = eventRepository.findAll(byCategoryAndPrice, PageRequest.of(0, 10));
        assertThat(results.getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-CON-1");

        var byKeywordAndDate = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(
                        "craft", "bengaluru", null,
                        baseNow.plusDays(8), baseNow.plusDays(12),
                        null, null
                ),
                baseNow
        );
        Page<Event> keywordResults = eventRepository.findAll(byKeywordAndDate, PageRequest.of(0, 10));
        assertThat(keywordResults.getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-TECH-1");
    }

    @Test
    void escapesLikeWildcardsAndHonorsMidnightFinalMicrosecondAndOffsetBoundaries() {
        Event wildcardEvent = new Event(
                "EVT-PCT-1", "100% Live _Acoustic_", null, "Club_50%", EventCategory.CONCERT,
                OffsetDateTime.of(2026, 12, 20, 23, 59, 59, 999_999_000, ZoneOffset.UTC),
                new BigDecimal("60.00"), 50, null
        );
        Event midnightBoundary = new Event(
                "EVT-MID-1", "Midnight Gala", null, "Zero Hour Hall", EventCategory.FESTIVAL,
                OffsetDateTime.of(2026, 12, 21, 0, 0, 0, 0, ZoneOffset.UTC),
                new BigDecimal("70.00"), 50, null
        );
        eventRepository.saveAndFlush(wildcardEvent);
        eventRepository.saveAndFlush(midnightBoundary);

        // '%' must match literal '%', not match unrelated upcoming events like Indie Symphony or Midnight Gala
        var literalPercent = EventSpecifications.searchUpcoming(
                new EventSearchCriteria("%", null, null, null, null, null, null),
                baseNow
        );
        assertThat(eventRepository.findAll(literalPercent, PageRequest.of(0, 10)).getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-PCT-1");

        // '_' in venue must match literal '_', not match spaces
        var literalUnderscore = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(null, "Club_50%", null, null, null, null, null),
                baseNow
        );
        assertThat(eventRepository.findAll(literalUnderscore, PageRequest.of(0, 10)).getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-PCT-1");

        // End of day UTC (.999999) includes 2026-12-20T23:59:59.999999Z and excludes 2026-12-21T00:00:00Z
        var dayEndRange = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(
                        null, null, null,
                        OffsetDateTime.of(2026, 12, 20, 0, 0, 0, 0, ZoneOffset.UTC),
                        com.eventpulse.modules.event.controller.FlexibleDateTimeParser.parse("2026-12-20", true),
                        null, null
                ),
                baseNow
        );
        assertThat(eventRepository.findAll(dayEndRange, PageRequest.of(0, 10)).getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-PCT-1");

        // Non-UTC +05:30 boundary covering 2026-12-21T05:30:00+05:30 (= 2026-12-21T00:00:00Z)
        var offsetBoundary = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(
                        null, null, null,
                        OffsetDateTime.of(2026, 12, 21, 5, 30, 0, 0, ZoneOffset.ofHoursMinutes(5, 30)),
                        OffsetDateTime.of(2026, 12, 21, 5, 30, 0, 0, ZoneOffset.ofHoursMinutes(5, 30)),
                        null, null
                ),
                baseNow
        );
        assertThat(eventRepository.findAll(offsetBoundary, PageRequest.of(0, 10)).getContent())
                .extracting(Event::getEventCode)
                .containsExactly("EVT-MID-1");
    }

    static Stream<Arguments> postgresSearchMatrix() {
        OffsetDateTime t0 = OffsetDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneOffset.UTC);
        return Stream.of(
                Arguments.of("all-upcoming", null, null, null, null, null, null, null, List.of("EVT-CON-1", "EVT-TECH-1", "EVT-CON-2")),
                Arguments.of("exclude-past-name", "Old Jazz", null, null, null, null, null, null, List.of()),
                Arguments.of("exclude-soft-deleted", "Ghost Rock", null, null, null, null, null, null, List.of()),
                Arguments.of("case-insensitive-name", "sYmPhOnY", null, null, null, null, null, null, List.of("EVT-CON-1")),
                Arguments.of("case-insensitive-venue", null, "nAtIoNaL sTaDiUm", null, null, null, null, null, List.of("EVT-CON-2")),
                Arguments.of("category-conference", null, null, EventCategory.CONFERENCE, null, null, null, null, List.of("EVT-TECH-1")),
                Arguments.of("category-concert", null, null, EventCategory.CONCERT, null, null, null, null, List.of("EVT-CON-1", "EVT-CON-2")),
                Arguments.of("category-sports-empty", null, null, EventCategory.SPORTS, null, null, null, null, List.of()),
                Arguments.of("min-price-exact-99", null, null, null, null, null, new BigDecimal("99.00"), null, List.of("EVT-TECH-1", "EVT-CON-2")),
                Arguments.of("max-price-exact-45", null, null, null, null, null, null, new BigDecimal("45.00"), List.of("EVT-CON-1")),
                Arguments.of("exact-price-point-45", null, null, null, null, null, new BigDecimal("45.00"), new BigDecimal("45.00"), List.of("EVT-CON-1")),
                Arguments.of("price-window-no-match", null, null, null, null, null, new BigDecimal("45.01"), new BigDecimal("98.99"), List.of()),
                Arguments.of("dateFrom-inclusive-tech", null, null, null, t0.plusDays(10), t0.plusDays(10), null, null, List.of("EVT-TECH-1")),
                Arguments.of("dateTo-cuts-off-before-con2", null, null, null, null, t0.plusDays(19), null, null, List.of("EVT-CON-1", "EVT-TECH-1")),
                Arguments.of("combined-name-and-category", "Rock", null, EventCategory.CONCERT, null, null, null, null, List.of("EVT-CON-2")),
                Arguments.of("mismatched-name-and-category", "Rock", null, EventCategory.CONFERENCE, null, null, null, null, List.of())
        );
    }

    @ParameterizedTest(name = "PostgreSQL search query: {0}")
    @MethodSource("postgresSearchMatrix")
    void executesRealPostgresSearchSpecificationMatrix(
            String label,
            String name,
            String venue,
            EventCategory category,
            OffsetDateTime dateFrom,
            OffsetDateTime dateTo,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            List<String> expectedCodes
    ) {
        var spec = EventSpecifications.searchUpcoming(
                new EventSearchCriteria(name, venue, category, dateFrom, dateTo, minPrice, maxPrice),
                baseNow
        );
        List<Event> found = eventRepository.findAll(
                spec, PageRequest.of(0, 20, Sort.by("eventDateTime").ascending())
        ).getContent();

        assertThat(found)
                .extracting(Event::getEventCode)
                .containsExactlyElementsOf(expectedCodes);
    }
}
