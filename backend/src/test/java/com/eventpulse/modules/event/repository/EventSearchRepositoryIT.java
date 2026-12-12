package com.eventpulse.modules.event.repository;

import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import java.util.UUID;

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
}
