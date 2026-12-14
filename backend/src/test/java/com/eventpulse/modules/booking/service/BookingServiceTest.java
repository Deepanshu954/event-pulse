package com.eventpulse.modules.booking.service;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ForbiddenOperationException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.domain.BookingIdempotencyKey;
import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.mapper.BookingMapper;
import com.eventpulse.modules.booking.repository.BookingIdempotencyKeyRepository;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.repository.EventRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingIdempotencyKeyRepository idempotencyKeyRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private UserRepository userRepository;

    private Clock fixedClock;
    private SimpleMeterRegistry meterRegistry;
    private BookingService bookingService;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        meterRegistry = new SimpleMeterRegistry();
        bookingService = new BookingService(
                bookingRepository,
                idempotencyKeyRepository,
                eventRepository,
                userRepository,
                new BookingMapper(fixedClock),
                fixedClock,
                meterRegistry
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
        assertThat(meterRegistry.counter("eventpulse.bookings.confirmed").count()).isEqualTo(1.0);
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
        assertThat(meterRegistry.counter("eventpulse.bookings.rejected").count()).isEqualTo(1.0);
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

    @Test
    void returnsOnlyLoggedInUsersBookings() {
        UUID userId = UUID.randomUUID();
        User user = new User("Alice", "alice@example.com", "$2a$12$hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", userId);
        OffsetDateTime now = OffsetDateTime.now(fixedClock);
        Event event = new Event("EVT-1", "Concert", null, "Arena", EventCategory.CONCERT, now.plusDays(4), BigDecimal.TEN, 20, null);
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        Booking booking = new Booking("BK-2026-AAA111", user, event, 2, BigDecimal.TEN, now);
        ReflectionTestUtils.setField(booking, "id", UUID.randomUUID());

        when(bookingRepository.findByUserIdWithEvent(userId, PageRequest.of(0, 20)))
                .thenReturn(new PageImpl<>(List.of(booking)));

        PageResponse<BookingResponse> page = bookingService.getMyBookings(userId, PageRequest.of(0, 20));
        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).bookingReference()).isEqualTo("BK-2026-AAA111");
    }

    @Test
    void cancelsEligibleBookingReturnsSeatsAndPreventsDoubleCancellation() {
        UUID ownerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        User owner = new User("Alice", "alice@example.com", "$2a$12$hash", Role.USER);
        ReflectionTestUtils.setField(owner, "id", ownerId);
        OffsetDateTime now = OffsetDateTime.now(fixedClock);
        Event event = new Event("EVT-1", "Concert", null, "Arena", EventCategory.CONCERT, now.plusDays(4), BigDecimal.TEN, 10, null);
        event.reserveSeats(2);
        ReflectionTestUtils.setField(event, "id", eventId);

        Booking booking = new Booking("BK-2026-CANCEL", owner, event, 2, BigDecimal.TEN, now.minusHours(2));
        ReflectionTestUtils.setField(booking, "id", bookingId);

        when(bookingRepository.findWithUserAndEventByIdForUpdate(bookingId)).thenReturn(Optional.of(booking));
        when(eventRepository.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(event));

        BookingResponse cancelled = bookingService.cancelBooking(bookingId, ownerId);
        assertThat(cancelled.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelled.cancelledAt()).isEqualTo(now);
        assertThat(cancelled.cancellable()).isFalse();
        assertThat(event.getSeatsAvailable()).isEqualTo(10);

        assertThatThrownBy(() -> bookingService.cancelBooking(bookingId, ownerId))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("already been cancelled");
        assertThat(event.getSeatsAvailable()).isEqualTo(10);
        assertThat(meterRegistry.counter("eventpulse.bookings.cancelled").count()).isEqualTo(1.0);
    }

    @Test
    void rejectsCancellationByNonOwnerOrAfterEventStart() {
        UUID ownerId = UUID.randomUUID();
        UUID intruderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        User owner = new User("Alice", "alice@example.com", "$2a$12$hash", Role.USER);
        ReflectionTestUtils.setField(owner, "id", ownerId);
        OffsetDateTime now = OffsetDateTime.now(fixedClock);
        Event startedEvent = new Event("EVT-PAST", "Started", null, "Arena", EventCategory.CONCERT, now.minusMinutes(1), BigDecimal.TEN, 8, null);
        ReflectionTestUtils.setField(startedEvent, "id", eventId);

        Booking booking = new Booking("BK-2026-OWN", owner, startedEvent, 2, BigDecimal.TEN, now.minusDays(1));
        ReflectionTestUtils.setField(booking, "id", bookingId);

        when(bookingRepository.findWithUserAndEventByIdForUpdate(bookingId)).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> bookingService.cancelBooking(bookingId, intruderId))
                .isInstanceOf(ForbiddenOperationException.class);

        when(eventRepository.findActiveByIdForUpdate(eventId)).thenReturn(Optional.of(startedEvent));
        assertThatThrownBy(() -> bookingService.cancelBooking(bookingId, ownerId))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("after the event has started");
        assertThat(startedEvent.getSeatsAvailable()).isEqualTo(8);
    }

    @Test
    void replaysExistingBookingForMatchingIdempotencyKeyAndRejectsPayloadMismatch() {
        UUID userId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(fixedClock);

        User owner = new User("Alice", "alice@example.com", "$2a$12$hash", Role.USER);
        ReflectionTestUtils.setField(owner, "id", userId);
        Event event = new Event("EVT-1", "Concert", null, "Arena", EventCategory.CONCERT, now.plusDays(4), BigDecimal.TEN, 8, null);
        ReflectionTestUtils.setField(event, "id", eventId);

        Booking existingBooking = new Booking("BK-2026-00RS-7K4M9", owner, event, 2, BigDecimal.TEN, now);
        ReflectionTestUtils.setField(existingBooking, "id", bookingId);
        BookingIdempotencyKey keyRecord = new BookingIdempotencyKey(
                userId, "idem-key-123", eventId, 2, existingBooking, now, now.plusHours(24)
        );

        when(idempotencyKeyRepository.findWithBookingByUserIdAndIdempotencyKey(userId, "idem-key-123"))
                .thenReturn(Optional.of(keyRecord));

        BookingResult replayed = bookingService.bookTicketsIdempotent(
                eventId, userId, new BookTicketsRequest(2), "  idem-key-123  "
        );
        assertThat(replayed.replayed()).isTrue();
        assertThat(replayed.booking().id()).isEqualTo(bookingId);
        verify(eventRepository, never()).findActiveByIdForUpdate(any());

        assertThatThrownBy(() -> bookingService.bookTicketsIdempotent(
                eventId, userId, new BookTicketsRequest(4), "idem-key-123"
        ))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("different booking request");

        assertThatThrownBy(() -> bookingService.bookTicketsIdempotent(
                eventId, userId, new BookTicketsRequest(1), "k".repeat(129)
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("128 characters");
    }
}
