package com.eventpulse.modules.booking.service;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ForbiddenOperationException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.mapper.BookingMapper;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.repository.EventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final BookingMapper bookingMapper;
    private final Clock clock;
    private final Counter bookingsConfirmedCounter;
    private final Counter bookingsCancelledCounter;
    private final Counter bookingsRejectedCounter;

    public BookingService(
            BookingRepository bookingRepository,
            EventRepository eventRepository,
            UserRepository userRepository,
            BookingMapper bookingMapper,
            Clock clock
    ) {
        this(bookingRepository, eventRepository, userRepository, bookingMapper, clock, new SimpleMeterRegistry());
    }

    @Autowired
    public BookingService(
            BookingRepository bookingRepository,
            EventRepository eventRepository,
            UserRepository userRepository,
            BookingMapper bookingMapper,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.bookingRepository = bookingRepository;
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.bookingMapper = bookingMapper;
        this.clock = clock;
        this.bookingsConfirmedCounter = Counter.builder("eventpulse.bookings.confirmed")
                .description("Confirmed ticket bookings")
                .register(meterRegistry);
        this.bookingsCancelledCounter = Counter.builder("eventpulse.bookings.cancelled")
                .description("Cancelled ticket bookings")
                .register(meterRegistry);
        this.bookingsRejectedCounter = Counter.builder("eventpulse.bookings.rejected")
                .description("Rejected booking attempts")
                .register(meterRegistry);
    }

    @Transactional(rollbackFor = Exception.class)
    public BookingResponse bookTickets(UUID eventId, UUID userId, BookTicketsRequest request) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Event event = eventRepository.findActiveByIdForUpdate(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found."));

        if (event.hasStarted(now)) {
            bookingsRejectedCounter.increment();
            throw new BusinessConflictException("Cannot book tickets for an event that has already started.");
        }

        try {
            event.reserveSeats(request.tickets());
        } catch (BusinessConflictException ex) {
            bookingsRejectedCounter.increment();
            throw ex;
        }
        User user = userRepository.getReferenceById(userId);

        Booking booking = new Booking(
                generateBookingReference(now),
                user,
                event,
                request.tickets(),
                event.getTicketPrice(),
                now
        );
        Booking saved = bookingRepository.save(booking);
        bookingsConfirmedCounter.increment();
        log.info("Booked {} ticket(s) ref={} eventId={} userId={}",
                saved.getTickets(), saved.getBookingReference(), eventId, userId);
        return bookingMapper.toResponse(saved);
    }

    public PageResponse<BookingResponse> getMyBookings(UUID userId, Pageable pageable) {
        return PageResponse.from(
                bookingRepository.findByUserIdWithEvent(userId, pageable)
                        .map(bookingMapper::toResponse)
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public BookingResponse cancelBooking(UUID bookingId, UUID currentUserId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Booking booking = bookingRepository.findWithUserAndEventByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found."));

        if (!booking.getUser().getId().equals(currentUserId)) {
            throw new ForbiddenOperationException("Only the user who made a booking can cancel it.");
        }

        // Acquire pessimistic lock on event before restoring seats to prevent lost updates
        Event lockedEvent = eventRepository.findActiveByIdForUpdate(booking.getEvent().getId())
                .orElseThrow(() -> new BusinessConflictException("Cannot cancel booking for a removed event."));

        booking.cancel(now);
        lockedEvent.releaseSeats(booking.getTickets());
        bookingsCancelledCounter.increment();

        log.info("Cancelled bookingId={} ref={} returnedTickets={} userId={}",
                bookingId, booking.getBookingReference(), booking.getTickets(), currentUserId);
        return bookingMapper.toResponse(booking);
    }

    private String generateBookingReference(OffsetDateTime now) {
        StringBuilder suffix = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            suffix.append(REF_CHARS.charAt(RANDOM.nextInt(REF_CHARS.length())));
        }
        return "BK-" + now.getYear() + "-" + suffix;
    }
}
