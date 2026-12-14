package com.eventpulse.modules.event.dto;

public record AdminEventSummaryResponse(
        long totalEvents,
        long totalAvailableSeats,
        long soldOutEvents
) {
}
