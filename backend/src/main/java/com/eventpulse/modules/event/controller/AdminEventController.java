package com.eventpulse.modules.event.controller;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.modules.event.dto.AdminEventSummaryResponse;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.service.EventService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/events")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin Events", description = "Administrative event inventory views")
@SecurityRequirement(name = "bearerAuth")
public class AdminEventController {

    private final EventService eventService;

    public AdminEventController(EventService eventService) {
        this.eventService = eventService;
    }

    @GetMapping
    @Operation(summary = "List all events for admin dashboard (upcoming and optionally past)")
    public ResponseEntity<PageResponse<EventResponse>> listAdminEvents(
            @RequestParam(defaultValue = "true") boolean includePast,
            @PageableDefault(size = 20, sort = "eventDateTime", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(eventService.listEventsForAdmin(includePast, pageable));
    }

    @GetMapping("/summary")
    @Operation(summary = "Retrieve server-wide inventory summary metrics for admin dashboard")
    public ResponseEntity<AdminEventSummaryResponse> summarizeAdminEvents(
            @RequestParam(defaultValue = "true") boolean includePast
    ) {
        return ResponseEntity.ok(eventService.summarizeEventsForAdmin(includePast));
    }
}
