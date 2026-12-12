package com.eventpulse.modules.event.service;

import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.AddSeatsRequest;
import com.eventpulse.modules.event.dto.CreateEventRequest;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.modules.event.mapper.EventMapper;
import com.eventpulse.modules.event.repository.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
}
