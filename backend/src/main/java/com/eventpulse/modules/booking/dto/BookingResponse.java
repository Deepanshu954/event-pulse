package com.eventpulse.modules.booking.dto;

import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.event.domain.EventCategory;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record BookingResponse(
        UUID id,
        String bookingReference,
        UUID eventId,
        String eventCode,
        String eventName,
        String venue,
        EventCategory category,
        OffsetDateTime eventDateTime,
        boolean eventDeleted,
        int tickets,
        BigDecimal unitPrice,
        BigDecimal totalPrice,
        BookingStatus status,
        OffsetDateTime bookedAt,
        OffsetDateTime cancelledAt,
        boolean cancellable
) {
}
