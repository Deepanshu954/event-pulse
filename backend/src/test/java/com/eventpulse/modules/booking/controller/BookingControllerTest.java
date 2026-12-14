package com.eventpulse.modules.booking.controller;

import com.eventpulse.common.config.ClockConfig;
import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.common.exception.ForbiddenOperationException;
import com.eventpulse.common.exception.GlobalExceptionHandler;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.security.AuthRateLimitFilter;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.auth.security.JwtAuthenticationFilter;
import com.eventpulse.modules.auth.security.JwtService;
import com.eventpulse.modules.auth.security.RestAccessDeniedHandler;
import com.eventpulse.modules.auth.security.RestAuthenticationEntryPoint;
import com.eventpulse.modules.auth.security.SecurityConfig;
import com.eventpulse.modules.booking.domain.BookingStatus;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.booking.dto.BookingSummaryResponse;
import com.eventpulse.modules.booking.service.BookingResult;
import com.eventpulse.modules.booking.service.BookingService;
import com.eventpulse.modules.event.domain.EventCategory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
@Import({
        ClockConfig.class,
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        JwtService.class,
        JwtAuthenticationFilter.class,
        AuthRateLimitFilter.class,
        RestAuthenticationEntryPoint.class,
        RestAccessDeniedHandler.class
})
@ActiveProfiles("test")
class BookingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;

    private UsernamePasswordAuthenticationToken authAs(Role role) {
        AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), "user@eventpulse.dev", "User", role);
        return new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
    }

    @Test
    void booksTicketsForAuthenticatedUserAndReturns201() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneOffset.UTC);

        BookingResponse response = new BookingResponse(
                bookingId, "BK-2026-0001", eventId, "EVT-CON-1", "Symphony Live",
                "Grand Hall", EventCategory.CONCERT, now.plusDays(10), false,
                2, new BigDecimal("75.00"), new BigDecimal("150.00"),
                BookingStatus.CONFIRMED, now, null, true
        );
        when(bookingService.bookTicketsIdempotent(eq(eventId), any(), any(), eq(null)))
                .thenReturn(new BookingResult(response, false));
        when(bookingService.bookTicketsIdempotent(eq(eventId), any(), any(), eq("retry-key-1")))
                .thenReturn(new BookingResult(response, true));

        mockMvc.perform(post("/api/events/{id}/book", eventId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tickets\": 2}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/events/{id}/book", eventId)
                        .with(authentication(authAs(Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tickets\": 2}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingReference").value("BK-2026-0001"))
                .andExpect(jsonPath("$.totalPrice").value(150.00))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mockMvc.perform(post("/api/events/{id}/book", eventId)
                        .with(authentication(authAs(Role.USER)))
                        .header("Idempotency-Key", "retry-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tickets\": 2}"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Idempotency-Replayed", "true"))
                .andExpect(jsonPath("$.bookingReference").value("BK-2026-0001"));
    }

    @Test
    void rejectsZeroNegativeAndDecimalTicketCountsWith400() throws Exception {
        UUID eventId = UUID.randomUUID();

        mockMvc.perform(post("/api/events/{id}/book", eventId)
                        .with(authentication(authAs(Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tickets\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.tickets").exists());

        mockMvc.perform(post("/api/events/{id}/book", eventId)
                        .with(authentication(authAs(Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tickets\": 2.5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsMyBookingsAndHandlesCancelResponses() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneOffset.UTC);
        BookingResponse active = new BookingResponse(
                bookingId, "BK-2026-ME1", eventId, "EVT-CON-1", "Symphony Live",
                "Grand Hall", EventCategory.CONCERT, now.plusDays(10), false,
                2, new BigDecimal("75.00"), new BigDecimal("150.00"),
                BookingStatus.CONFIRMED, now, null, true
        );
        BookingResponse cancelled = new BookingResponse(
                bookingId, "BK-2026-ME1", eventId, "EVT-CON-1", "Symphony Live",
                "Grand Hall", EventCategory.CONCERT, now.plusDays(10), false,
                2, new BigDecimal("75.00"), new BigDecimal("150.00"),
                BookingStatus.CANCELLED, now, now.plusHours(1), false
        );

        when(bookingService.getMyBookings(any(), any()))
                .thenReturn(new PageResponse<>(List.of(active), 0, 20, 1, 1, true, true));
        when(bookingService.getMyBookingsSummary(any()))
                .thenReturn(new BookingSummaryResponse(3L, 7L, new BigDecimal("420.00")));
        when(bookingService.cancelBooking(eq(bookingId), any()))
                .thenReturn(cancelled)
                .thenThrow(new ForbiddenOperationException("Only the user who made a booking can cancel it."))
                .thenThrow(new BusinessConflictException("Booking has already been cancelled."));

        mockMvc.perform(get("/api/bookings/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/bookings/me").with(authentication(authAs(Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bookingReference").value("BK-2026-ME1"));

        mockMvc.perform(get("/api/bookings/me/summary").with(authentication(authAs(Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedOrders").value(3))
                .andExpect(jsonPath("$.activeTicketsHeld").value(7))
                .andExpect(jsonPath("$.totalConfirmedSpend").value(420.00));

        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).with(authentication(authAs(Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellable").value(false));

        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).with(authentication(authAs(Role.USER))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/bookings/{id}/cancel", bookingId).with(authentication(authAs(Role.USER))))
                .andExpect(status().isConflict());
    }
}
