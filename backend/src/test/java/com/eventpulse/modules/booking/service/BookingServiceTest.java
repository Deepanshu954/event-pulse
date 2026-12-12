package com.eventpulse.modules.booking.service;

import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.mapper.BookingMapper;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private UserRepository userRepository;

    private Clock fixedClock;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        bookingService = new BookingService(
                bookingRepository,
                eventRepository,
                userRepository,
                new BookingMapper(fixedClock),
                fixedClock
        );
    }

    @Test
    void booksTicketsAtomicallySnapshotsTotalPriceAndDeductsSeats() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        User user = new User("Alice", "alice@example.com", "$2a$12$hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", userId);

        OffsetDateTime eventTime = OffsetDateTime.now(fixedClock).plusDays(5);
        Event event = new Event(
                "EVT-ROCK-1", "Rock Night", null, "Arena", EventCategory.CONCERT,
                eventTime, new BigDecimal("75.50"), 10, UUID.randomUUID()
        );
        ReflectionTestUtils.setField(event, "id", eventId);

        when(eventRepository.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(event));
        when(userRepository.getReferenceById(userId)).thenReturn(user);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", UUID.randomUUID());
            return b;
        });

        BookingResponse response = bookingService.bookTickets(eventId, userId, new BookTicketsRequest(3));

        assertThat(event.getSeatsAvailable()).isEqualTo(7);
        assertThat(response.tickets()).isEqualTo(3);
        assertThat(response.unitPrice()).isEqualByComparingTo("75.50");
        assertThat(response.totalPrice()).isEqualByComparingTo("226.50");
        assertThat(response.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.bookingReference()).startsWith("BK-");
        assertThat(response.bookedAt()).isEqualTo(OffsetDateTime.now(fixedClock));
        assertThat(response.cancellable()).isTrue();
    }

    @Test
    void rejectsBookingWhenRequestedTicketsExceedAvailableSeatsWithoutModifyingInventory() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        OffsetDateTime eventTime = OffsetDateTime.now(fixedClock).plusDays(5);
        Event event = new Event(
                "EVT-LOW-1", "Indie Night", null, "Club", EventCategory.CONCERT,
                eventTime, new BigDecimal("50.00"), 2, UUID.randomUUID()
        );
        ReflectionTestUtils.setField(event, "id", eventId);
        when(eventRepository.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(event));

        assertThatThrownBy(() -> bookingService.bookTickets(eventId, userId, new BookTicketsRequest(3)))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("Only 2 seat");
        assertThat(event.getSeatsAvailable()).isEqualTo(2);
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void rejectsBookingForPastOrStartedEvent() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        OffsetDateTime pastEventTime = OffsetDateTime.now(fixedClock).minusMinutes(1);
        Event pastEvent = new Event(
                "EVT-OLD-1", "Past Concert", null, "Hall", EventCategory.CONCERT,
                pastEventTime, new BigDecimal("50.00"), 10, UUID.randomUUID()
        );
        ReflectionTestUtils.setField(pastEvent, "id", eventId);
        when(eventRepository.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(pastEvent));

        assertThatThrownBy(() -> bookingService.bookTickets(eventId, userId, new BookTicketsRequest(1)))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already started");
        assertThat(pastEvent.getSeatsAvailable()).isEqualTo(10);
        verify(bookingRepository, never()).save(any());
    }

    @Test
    void throwsNotFoundWhenBookingMissingEvent() {
        UUID eventId = UUID.randomUUID();
        when(eventRepository.findActiveByIdForUpdate(eventId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.bookTickets(eventId, UUID.randomUUID(), new BookTicketsRequest(1)))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
