package com.eventpulse.modules.booking.service;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ForbiddenOperationException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.domain.BookingIdempotencyKey;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.dto.BookingSummaryResponse;
import com.eventpulse.modules.booking.mapper.BookingMapper;
import com.eventpulse.modules.booking.repository.BookingIdempotencyKeyRepository;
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

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final BookingRepository bookingRepository;
    private final BookingIdempotencyKeyRepository idempotencyKeyRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final BookingMapper bookingMapper;
    private final Clock clock;
    private final Counter bookingsConfirmedCounter;
    private final Counter bookingsCancelledCounter;
    private final Counter bookingsRejectedCounter;

    public BookingService(
            BookingRepository bookingRepository,
            BookingIdempotencyKeyRepository idempotencyKeyRepository,
            EventRepository eventRepository,
            UserRepository userRepository,
            BookingMapper bookingMapper,
            Clock clock
    ) {
        this(
                bookingRepository,
                idempotencyKeyRepository,
                eventRepository,
                userRepository,
                bookingMapper,
                clock,
                new SimpleMeterRegistry()
        );
    }

    @Autowired
    public BookingService(
            BookingRepository bookingRepository,
            BookingIdempotencyKeyRepository idempotencyKeyRepository,
            EventRepository eventRepository,
            UserRepository userRepository,
            BookingMapper bookingMapper,
            Clock clock,
            MeterRegistry meterRegistry
    ) {
        this.bookingRepository = bookingRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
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
        return bookTicketsIdempotent(eventId, userId, request, null).booking();
    }

    @Transactional(rollbackFor = Exception.class)
    public BookingResult bookTicketsIdempotent(
            UUID eventId,
            UUID userId,
            BookTicketsRequest request,
            String rawIdempotencyKey
    ) {
        String normalizedKey = normalizeIdempotencyKey(rawIdempotencyKey);
        if (normalizedKey != null) {
            Optional<BookingIdempotencyKey> existing = idempotencyKeyRepository
                    .findWithBookingByUserIdAndIdempotencyKey(userId, normalizedKey);
            if (existing.isPresent()) {
                return verifyAndReplayIdempotentBooking(existing.get(), eventId, request.tickets());
            }
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        Event event = eventRepository.findActiveByIdForUpdate(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found."));

        // Re-check inside the pessimistic event lock so concurrent duplicate retries serialize cleanly.
        if (normalizedKey != null) {
            Optional<BookingIdempotencyKey> existingUnderLock = idempotencyKeyRepository
                    .findWithBookingByUserIdAndIdempotencyKey(userId, normalizedKey);
            if (existingUnderLock.isPresent()) {
                return verifyAndReplayIdempotentBooking(existingUnderLock.get(), eventId, request.tickets());
            }
        }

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
        if (normalizedKey != null) {
            idempotencyKeyRepository.save(new BookingIdempotencyKey(
                    userId,
                    normalizedKey,
                    eventId,
                    request.tickets(),
                    saved,
                    now,
                    now.plus(IDEMPOTENCY_TTL)
            ));
        }

        bookingsConfirmedCounter.increment();
        log.info("Booked {} ticket(s) ref={} eventId={} userId={} idempotent={}",
                saved.getTickets(), saved.getBookingReference(), eventId, userId, normalizedKey != null);
        return new BookingResult(bookingMapper.toResponse(saved), false);
    }

    public PageResponse<BookingResponse> getMyBookings(UUID userId, Pageable pageable) {
        return PageResponse.from(
                bookingRepository.findByUserIdWithEvent(userId, pageable)
                        .map(bookingMapper::toResponse)
        );
    }

    public BookingSummaryResponse getMyBookingsSummary(UUID userId) {
        List<Object[]> rows = bookingRepository.summarizeConfirmedByUserIdRaw(userId);
        if (rows == null || rows.isEmpty()) {
            return new BookingSummaryResponse(0L, 0L, BigDecimal.ZERO);
        }
        Object[] row = rows.getFirst();
        long confirmedOrders = row[0] != null ? ((Number) row[0]).longValue() : 0L;
        long activeTickets = row[1] != null ? ((Number) row[1]).longValue() : 0L;
        BigDecimal totalSpend = toBigDecimal(row[2]);
        return new BookingSummaryResponse(confirmedOrders, activeTickets, totalSpend);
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

    private static BigDecimal toBigDecimal(Object raw) {
        if (raw == null) {
            return BigDecimal.ZERO;
        }
        if (raw instanceof BigDecimal bd) {
            return bd;
        }
        return new BigDecimal(raw.toString());
    }

    private BookingResult verifyAndReplayIdempotentBooking(
            BookingIdempotencyKey record,
            UUID eventId,
            int requestedTickets
    ) {
        if (!record.getEventId().equals(eventId) || record.getTickets() != requestedTickets) {
            throw new BusinessConflictException(
                    "Idempotency-Key was already used for a different booking request."
            );
        }
        return new BookingResult(bookingMapper.toResponse(record.getBooking()), true);
    }

    private static String normalizeIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String trimmed = rawKey.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new IllegalArgumentException(
                    "Idempotency-Key header must not exceed " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters."
            );
        }
        return trimmed;
    }

    private String generateBookingReference(OffsetDateTime now) {
        long seq = Math.max(0L, bookingRepository.nextBookingSequence());
        String base36Seq = Long.toString(seq, 36).toUpperCase(Locale.ROOT);
        String paddedSeq = base36Seq.length() >= 4
                ? base36Seq
                : "0".repeat(4 - base36Seq.length()) + base36Seq;

        StringBuilder entropy = new StringBuilder(5);
        for (int i = 0; i < 5; i++) {
            entropy.append(REF_CHARS.charAt(RANDOM.nextInt(REF_CHARS.length())));
        }
        String reference = "BK-" + now.getYear() + "-" + paddedSeq + "-" + entropy;
        return reference.length() <= 24 ? reference : reference.substring(0, 24);
    }
}
