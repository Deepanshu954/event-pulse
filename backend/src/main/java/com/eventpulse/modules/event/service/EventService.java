package com.eventpulse.modules.event.service;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ResourceNotFoundException;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.dto.AddSeatsRequest;
import com.eventpulse.modules.event.dto.AdminEventSummaryResponse;
import com.eventpulse.modules.event.dto.CreateEventRequest;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.modules.event.mapper.EventMapper;
import com.eventpulse.modules.event.repository.EventRepository;
import com.eventpulse.modules.event.repository.EventSpecifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private final EventRepository eventRepository;
    private final EventMapper eventMapper;
    private final Clock clock;

    public EventService(EventRepository eventRepository, EventMapper eventMapper, Clock clock) {
        this.eventRepository = eventRepository;
        this.eventMapper = eventMapper;
        this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public EventResponse createEvent(CreateEventRequest request, UUID adminUserId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (!request.eventDateTime().isAfter(now)) {
            throw new BusinessConflictException("Event date and time must be in the future.");
        }

        String normalizedCode = Event.normalizeCode(request.eventCode());
        if (eventRepository.existsActiveByEventCode(normalizedCode)) {
            throw new BusinessConflictException("Event code '" + normalizedCode + "' already exists.");
        }

        Event event = new Event(
                normalizedCode,
                request.name(),
                request.description(),
                request.venue(),
                request.category(),
                request.eventDateTime(),
                request.ticketPrice(),
                request.seatsAvailable(),
                adminUserId
        );

        Event saved = eventRepository.save(event);
        log.info("Created eventId={} eventCode={}", saved.getId(), saved.getEventCode());
        return eventMapper.toResponse(saved);
    }

    public EventResponse getEventById(UUID eventId) {
        Event event = eventRepository.findActiveById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found."));
        return eventMapper.toResponse(event);
    }

    public PageResponse<EventResponse> listUpcomingEvents(Pageable pageable) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return PageResponse.from(eventRepository.findAllUpcoming(now, pageable).map(eventMapper::toResponse));
    }

    public PageResponse<EventResponse> searchUpcomingEvents(EventSearchCriteria criteria, Pageable pageable) {
        if (criteria != null) {
            if (criteria.dateFrom() != null && criteria.dateTo() != null
                    && criteria.dateFrom().isAfter(criteria.dateTo())) {
                throw new IllegalArgumentException("dateFrom cannot be after dateTo.");
            }
            if (criteria.minPrice() != null && criteria.maxPrice() != null
                    && criteria.minPrice().compareTo(criteria.maxPrice()) > 0) {
                throw new IllegalArgumentException("minPrice cannot exceed maxPrice.");
            }
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        return PageResponse.from(
                eventRepository.findAll(EventSpecifications.searchUpcoming(criteria, now), pageable)
                        .map(eventMapper::toResponse)
        );
    }

    @Transactional(rollbackFor = Exception.class)
    public EventResponse updateEvent(UUID eventId, UpdateEventRequest request) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Event event = eventRepository.findActiveByIdForUpdate(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found."));

        if (!event.hasStarted(now) && !request.eventDateTime().isAfter(now)) {
            throw new BusinessConflictException("Upcoming event date and time must remain in the future.");
        }

        String normalizedCode = Event.normalizeCode(request.eventCode());
        if (eventRepository.existsActiveByEventCodeAndIdNot(normalizedCode, eventId)) {
            throw new BusinessConflictException("Event code '" + normalizedCode + "' already exists.");
        }

        event.updateMetadata(
                normalizedCode,
                request.name(),
                request.description(),
                request.venue(),
                request.category(),
                request.eventDateTime(),
                request.ticketPrice()
        );

        if (request.seatsAvailable() != null && request.seatsAvailable() != event.getSeatsAvailable()) {
            event.resetUnbookedCapacity(request.seatsAvailable());
        }

        log.info("Updated eventId={} eventCode={}", event.getId(), event.getEventCode());
        return eventMapper.toResponse(event);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteEvent(UUID eventId) {
        Event event = eventRepository.findActiveByIdForUpdate(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found."));

        event.markDeleted(OffsetDateTime.now(clock));
        log.info("Soft deleted eventId={} eventCode={}", event.getId(), event.getEventCode());
    }

    @Transactional(rollbackFor = Exception.class)
    public EventResponse addSeats(UUID eventId, AddSeatsRequest request) {
        Event event = eventRepository.findActiveByIdForUpdate(eventId)
                .orElseThrow(() -> new ResourceNotFoundException("Event not found."));

        event.addSeats(request.seats());
        log.info("Added {} seats to eventId={}; seatsAvailable={}",
                request.seats(), event.getId(), event.getSeatsAvailable());
        return eventMapper.toResponse(event);
    }

    public PageResponse<EventResponse> listEventsForAdmin(boolean includePast, Pageable pageable) {
        if (includePast) {
            return PageResponse.from(eventRepository.findAllActive(pageable).map(eventMapper::toResponse));
        }
        return PageResponse.from(eventRepository.findAllUpcoming(OffsetDateTime.now(clock), pageable)
                .map(eventMapper::toResponse));
    }

    public AdminEventSummaryResponse summarizeEventsForAdmin(boolean includePast) {
        List<Object[]> rows = eventRepository.summarizeActiveEventsRaw(includePast, OffsetDateTime.now(clock));
        if (rows == null || rows.isEmpty()) {
            return new AdminEventSummaryResponse(0L, 0L, 0L);
        }
        Object[] row = rows.getFirst();
        long totalEvents = row[0] != null ? ((Number) row[0]).longValue() : 0L;
        long totalAvailableSeats = row[1] != null ? ((Number) row[1]).longValue() : 0L;
        long soldOutEvents = row[2] != null ? ((Number) row[2]).longValue() : 0L;
        return new AdminEventSummaryResponse(totalEvents, totalAvailableSeats, soldOutEvents);
    }
}
