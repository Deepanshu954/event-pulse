package com.eventpulse.modules.event.mapper;

import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.dto.EventResponse;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.OffsetDateTime;

@Component
public class EventMapper {

    private final Clock clock;

    public EventMapper(Clock clock) {
        this.clock = clock;
    }

    public EventResponse toResponse(Event event) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return new EventResponse(
                event.getId(),
                event.getEventCode(),
                event.getName(),
                event.getDescription(),
                event.getVenue(),
                event.getCategory(),
                event.getEventDateTime(),
                event.getTicketPrice(),
                event.getSeatsAvailable(),
                event.getTotalSeats(),
                event.getSeatsAvailable() == 0,
                event.hasStarted(now),
                event.getCreatedAt(),
                event.getUpdatedAt()
        );
    }
}
