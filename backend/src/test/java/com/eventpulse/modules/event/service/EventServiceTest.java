package com.eventpulse.modules.event.service;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.AddSeatsRequest;
import com.eventpulse.modules.event.dto.CreateEventRequest;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.modules.event.mapper.EventMapper;
import com.eventpulse.modules.event.repository.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventRepository eventRepository;

    private Clock fixedClock;
    private EventService eventService;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        eventService = new EventService(eventRepository, new EventMapper(fixedClock), fixedClock);
    }

    @Test
    void createsEventWhenCodeIsUniqueAndDateIsInFuture() {
        OffsetDateTime futureDate = OffsetDateTime.now(fixedClock).plusDays(14);
        CreateEventRequest request = new CreateEventRequest(
                "evt-rock-01",
                "Indie Rock Night",
                "Open air gig",
                "Phoenix Arena",
                EventCategory.CONCERT,
                futureDate,
                new BigDecimal("59.99"),
                150
        );
        UUID adminId = UUID.randomUUID();
        when(eventRepository.existsActiveByEventCode("EVT-ROCK-01")).thenReturn(false);
        when(eventRepository.save(any(Event.class))).thenAnswer(inv -> {
            Event e = inv.getArgument(0);
            ReflectionTestUtils.setField(e, "id", UUID.randomUUID());
            return e;
        });

        EventResponse response = eventService.createEvent(request, adminId);

        assertThat(response.eventCode()).isEqualTo("EVT-ROCK-01");
        assertThat(response.seatsAvailable()).isEqualTo(150);
        assertThat(response.totalSeats()).isEqualTo(150);
        assertThat(response.soldOut()).isFalse();
        assertThat(response.started()).isFalse();
    }

    @Test
    void rejectsDuplicateEventCodeOnCreateAndUpdate() {
        OffsetDateTime futureDate = OffsetDateTime.now(fixedClock).plusDays(10);
        CreateEventRequest createReq = new CreateEventRequest(
                "EVT-DUP-1", "Dup", null, "Hall A", EventCategory.SPORTS, futureDate, BigDecimal.TEN, 50
        );
        when(eventRepository.existsActiveByEventCode("EVT-DUP-1")).thenReturn(true);

        assertThatThrownBy(() -> eventService.createEvent(createReq, UUID.randomUUID()))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already exists");

        UUID id = UUID.randomUUID();
        Event existing = new Event("EVT-OLD-1", "Old", null, "Hall A", EventCategory.SPORTS, futureDate, BigDecimal.TEN, 50, UUID.randomUUID());
        ReflectionTestUtils.setField(existing, "id", id);
        when(eventRepository.findActiveByIdForUpdate(id)).thenReturn(Optional.of(existing));
        when(eventRepository.existsActiveByEventCodeAndIdNot("EVT-DUP-1", id)).thenReturn(true);

        UpdateEventRequest updateReq = new UpdateEventRequest(
                "EVT-DUP-1", "New", null, "Hall B", EventCategory.SPORTS, futureDate, BigDecimal.TEN, 50
        );
        assertThatThrownBy(() -> eventService.updateEvent(id, updateReq))
                .isInstanceOf(BusinessConflictException.class);
    }

    @Test
    void rejectsCreatingEventInThePast() {
        OffsetDateTime pastDate = OffsetDateTime.now(fixedClock).minusHours(2);
        CreateEventRequest request = new CreateEventRequest(
                "EVT-PAST-1", "Past Show", null, "Hall", EventCategory.THEATRE, pastDate, BigDecimal.TEN, 20
        );

        assertThatThrownBy(() -> eventService.createEvent(request, UUID.randomUUID()))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("future");
    }

    @Test
    void addsSeatsUsingPessimisticLockAndSoftDeletesEvent() {
        UUID id = UUID.randomUUID();
        OffsetDateTime futureDate = OffsetDateTime.now(fixedClock).plusDays(7);
        Event existing = new Event("EVT-ADD-1", "Summit", null, "Expo", EventCategory.CONFERENCE, futureDate, BigDecimal.valueOf(150), 10, UUID.randomUUID());
        ReflectionTestUtils.setField(existing, "id", id);

        when(eventRepository.findActiveByIdForUpdate(id)).thenReturn(Optional.of(existing));

        EventResponse updated = eventService.addSeats(id, new AddSeatsRequest(50));
        assertThat(updated.seatsAvailable()).isEqualTo(60);
        assertThat(updated.totalSeats()).isEqualTo(60);

        eventService.deleteEvent(id);
        assertThat(existing.isDeleted()).isTrue();
    }

    @Test
    void throwsNotFoundWhenAddingSeatsToMissingEvent() {
        UUID missingId = UUID.randomUUID();
        when(eventRepository.findActiveByIdForUpdate(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.addSeats(missingId, new AddSeatsRequest(10)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatesEventDetailsAndRejectsInvalidSearchRanges() {
        UUID id = UUID.randomUUID();
        OffsetDateTime futureDate = OffsetDateTime.now(fixedClock).plusDays(7);
        Event existing = new Event("EVT-UPD-1", "Old Title", null, "Old Hall", EventCategory.CONCERT, futureDate, BigDecimal.valueOf(40), 50, UUID.randomUUID());
        ReflectionTestUtils.setField(existing, "id", id);

        when(eventRepository.findActiveByIdForUpdate(id)).thenReturn(Optional.of(existing));
        when(eventRepository.existsActiveByEventCodeAndIdNot("EVT-UPD-1", id)).thenReturn(false);

        EventResponse updated = eventService.updateEvent(id, new UpdateEventRequest(
                "evt-upd-1", "New Title", "Updated desc", "New Arena", EventCategory.FESTIVAL, futureDate.plusDays(1), BigDecimal.valueOf(60), 80
        ));
        assertThat(updated.name()).isEqualTo("New Title");
        assertThat(updated.totalSeats()).isEqualTo(80);

        when(eventRepository.findActiveById(id)).thenReturn(Optional.of(existing));
        assertThat(eventService.getEventById(id).eventCode()).isEqualTo("EVT-UPD-1");

        PageRequest pageable = PageRequest.of(0, 12);
        when(eventRepository.findAllUpcoming(any(), eq(pageable))).thenReturn(new PageImpl<>(List.of(existing)));
        assertThat(eventService.listUpcomingEvents(pageable).content()).hasSize(1);

        when(eventRepository.findAllActive(pageable)).thenReturn(new PageImpl<>(List.of(existing)));
        assertThat(eventService.listEventsForAdmin(true, pageable).content()).hasSize(1);
        assertThat(eventService.listEventsForAdmin(false, pageable).content()).hasSize(1);

        when(eventRepository.findAll(ArgumentMatchers.<Specification<Event>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(existing)));
        PageResponse<EventResponse> searched = eventService.searchUpcomingEvents(
                new EventSearchCriteria("New", null, EventCategory.FESTIVAL, null, null, null, null), pageable
        );
        assertThat(searched.content()).hasSize(1);

        assertThatThrownBy(() -> eventService.searchUpcomingEvents(
                new EventSearchCriteria(null, null, null, futureDate.plusDays(5), futureDate, null, null), pageable
        )).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> eventService.searchUpcomingEvents(
                new EventSearchCriteria(null, null, null, null, null, BigDecimal.valueOf(200), BigDecimal.valueOf(50)), pageable
        )).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void protectsBookedInventoryAndFutureScheduleDuringEventUpdate() {
        UUID id = UUID.randomUUID();
        OffsetDateTime futureDate = OffsetDateTime.now(fixedClock).plusDays(7);
        Event bookedEvent = new Event(
                "EVT-BKD-1", "Booked Show", null, "Hall", EventCategory.CONCERT,
                futureDate, BigDecimal.valueOf(50), 20, UUID.randomUUID()
        );
        ReflectionTestUtils.setField(bookedEvent, "id", id);
        bookedEvent.reserveSeats(5); // seatsAvailable=15, totalSeats=20

        when(eventRepository.findActiveByIdForUpdate(id)).thenReturn(Optional.of(bookedEvent));
        when(eventRepository.existsActiveByEventCodeAndIdNot("EVT-BKD-1", id)).thenReturn(false);

        // Metadata-only edit (seatsAvailable=null) succeeds cleanly without corrupting seats
        EventResponse updated = eventService.updateEvent(id, new UpdateEventRequest(
                "EVT-BKD-1", "Booked Show Renamed", null, "Hall B", EventCategory.CONCERT,
                futureDate.plusDays(2), BigDecimal.valueOf(55), null
        ));
        assertThat(updated.seatsAvailable()).isEqualTo(15);
        assertThat(updated.totalSeats()).isEqualTo(20);

        // Attempting to overwrite seats directly while active bookings exist is rejected
        UpdateEventRequest overwriteSeatsReq = new UpdateEventRequest(
                "EVT-BKD-1", "Booked Show Renamed", null, "Hall B", EventCategory.CONCERT,
                futureDate.plusDays(2), BigDecimal.valueOf(55), 25
        );
        assertThatThrownBy(() -> eventService.updateEvent(id, overwriteSeatsReq))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("booked seat(s)");

        // Moving an upcoming event into the past is rejected
        UpdateEventRequest pastReq = new UpdateEventRequest(
                "EVT-BKD-1", "Booked Show Renamed", null, "Hall B", EventCategory.CONCERT,
                OffsetDateTime.now(fixedClock).minusMinutes(5), BigDecimal.valueOf(55), null
        );
        assertThatThrownBy(() -> eventService.updateEvent(id, pastReq))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("future");
    }
}
