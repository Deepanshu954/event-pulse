package com.eventpulse.modules.event.dto;

import com.eventpulse.modules.event.domain.EventCategory;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record EventResponse(
        UUID id,
        String eventCode,
        String name,
        String description,
        String venue,
        EventCategory category,
        OffsetDateTime eventDateTime,
        BigDecimal ticketPrice,
        int seatsAvailable,
        int totalSeats,
        boolean soldOut,
        boolean started,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
