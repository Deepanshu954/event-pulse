package com.eventpulse.modules.booking.controller;

import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.dto.BookingSummaryResponse;
import com.eventpulse.modules.booking.service.BookingResult;
import com.eventpulse.modules.booking.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api")
@Tag(name = "Bookings", description = "Atomic ticket booking, personal booking history, and cancellation")
@SecurityRequirement(name = "bearerAuth")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/events/{id}/book")
    @Operation(summary = "Book tickets for an upcoming event")
    public ResponseEntity<BookingResponse> bookTickets(
            @PathVariable UUID id,
            @Valid @RequestBody BookTicketsRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        BookingResult result = bookingService.bookTicketsIdempotent(id, currentUser.id(), request, idempotencyKey);
        if (result.replayed()) {
            return ResponseEntity.ok()
                    .header("X-Idempotency-Replayed", "true")
                    .body(result.booking());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result.booking());
    }

    @GetMapping("/bookings/me")
    @Operation(summary = "List the logged-in user's bookings")
    public ResponseEntity<PageResponse<BookingResponse>> getMyBookings(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PageableDefault(size = 20, sort = "bookedAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(bookingService.getMyBookings(currentUser.id(), pageable));
    }

    @GetMapping("/bookings/me/summary")
    @Operation(summary = "Retrieve server-wide confirmed booking totals for the logged-in user")
    public ResponseEntity<BookingSummaryResponse> getMyBookingsSummary(
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(bookingService.getMyBookingsSummary(currentUser.id()));
    }

    @PostMapping("/bookings/{id}/cancel")
    @Operation(summary = "Cancel an eligible booking and return its tickets to the event")
    public ResponseEntity<BookingResponse> cancelBooking(
            @PathVariable UUID id,
            @AuthenticationPrincipal AuthenticatedUser currentUser
    ) {
        return ResponseEntity.ok(bookingService.cancelBooking(id, currentUser.id()));
    }
}
