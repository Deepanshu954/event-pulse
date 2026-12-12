package com.eventpulse.modules.event.controller;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.AddSeatsRequest;
import com.eventpulse.modules.event.dto.CreateEventRequest;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.modules.event.service.EventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/events")
@Tag(name = "Events", description = "Event catalog, search, and administration")
@SecurityRequirement(name = "bearerAuth")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Create a new event (Admin only)")
    public ResponseEntity<EventResponse> createEvent(
            @Valid @RequestBody CreateEventRequest request,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        EventResponse created = eventService.createEvent(request, currentUser.id());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    @Operation(summary = "List all upcoming events")
    public ResponseEntity<PageResponse<EventResponse>> listUpcomingEvents(
            @PageableDefault(size = 12, sort = "eventDateTime", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(eventService.listUpcomingEvents(pageable));
    }

    @GetMapping("/search")
    @Operation(summary = "Search upcoming events by name, venue, category, date range, or price range")
    public ResponseEntity<PageResponse<EventResponse>> searchEvents(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String venue,
            @RequestParam(required = false) EventCategory category,
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @PageableDefault(size = 12, sort = "eventDateTime", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        OffsetDateTime parsedFrom = FlexibleDateTimeParser.parse(
                dateFrom != null && !dateFrom.isBlank() ? dateFrom : startDate, false
        );
        OffsetDateTime parsedTo = FlexibleDateTimeParser.parse(
                dateTo != null && !dateTo.isBlank() ? dateTo : endDate, true
        );
        EventSearchCriteria criteria = new EventSearchCriteria(
                name, venue, category, parsedFrom, parsedTo, minPrice, maxPrice
        );
        return ResponseEntity.ok(eventService.searchUpcomingEvents(criteria, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a single event by ID")
    public ResponseEntity<EventResponse> getEvent(@PathVariable UUID id) {
        return ResponseEntity.ok(eventService.getEventById(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Update an event's details (Admin only)")
    public ResponseEntity<EventResponse> updateEvent(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateEventRequest request
    ) {
        return ResponseEntity.ok(eventService.updateEvent(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Soft delete an event (Admin only)")
    public ResponseEntity<Void> deleteEvent(@PathVariable UUID id) {
        eventService.deleteEvent(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/add-seats")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Add additional seats to an event (Admin only)")
    public ResponseEntity<EventResponse> addSeats(
            @PathVariable UUID id,
            @Valid @RequestBody AddSeatsRequest request
    ) {
        return ResponseEntity.ok(eventService.addSeats(id, request));
    }
}
