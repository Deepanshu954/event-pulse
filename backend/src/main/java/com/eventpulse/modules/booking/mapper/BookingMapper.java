package com.eventpulse.modules.booking.mapper;

import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.event.domain.Event;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;

@Component
public class BookingMapper {

    private final Clock clock;

    public BookingMapper(Clock clock) {
        this.clock = clock;
    }

    public BookingResponse toResponse(Booking booking) {
        Event event = booking.getEvent();
        OffsetDateTime now = OffsetDateTime.now(clock);
        return new BookingResponse(
                booking.getId(),
                booking.getBookingReference(),
                event.getId(),
                event.getEventCode(),
                event.getName(),
                event.getVenue(),
                event.getCategory(),
                event.getEventDateTime(),
                event.isDeleted(),
                booking.getTickets(),
                booking.getUnitPrice(),
                booking.getTotalPrice(),
                booking.getStatus(),
                booking.getBookedAt(),
                booking.getCancelledAt(),
                booking.isCancellable(now)
        );
    }
}
