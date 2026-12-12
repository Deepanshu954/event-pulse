package com.eventpulse.modules.event.controller;

import com.eventpulse.common.config.ClockConfig;
import com.eventpulse.common.exception.GlobalExceptionHandler;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.security.AuthRateLimitFilter;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.auth.security.JwtAuthenticationFilter;
import com.eventpulse.modules.auth.security.JwtService;
import com.eventpulse.modules.auth.security.RestAccessDeniedHandler;
import com.eventpulse.modules.auth.security.RestAuthenticationEntryPoint;
import com.eventpulse.modules.auth.security.SecurityConfig;
import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.service.EventService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({EventController.class, AdminEventController.class})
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
class EventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

    private UsernamePasswordAuthenticationToken authAs(Role role) {
        AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), "actor@eventpulse.dev", "Actor", role);
        return new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
    }

    @Test
    void blocksUnauthenticatedAndNonAdminUsersFromCreatingEvents() throws Exception {
        String validBody = """
                {
                  "eventCode": "EVT-CON-1",
                  "name": "Symphony Live",
                  "venue": "Grand Hall",
                  "category": "concert",
                  "eventDateTime": "2027-02-01T19:00:00Z",
                  "ticketPrice": 75.00,
                  "seatsAvailable": 200
                }
                """;

        mockMvc.perform(post("/api/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/events")
                        .with(authentication(authAs(Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsAdminToCreateUpdateDeleteAndAddSeats() throws Exception {
        UUID eventId = UUID.randomUUID();
        OffsetDateTime date = OffsetDateTime.of(2027, 2, 1, 19, 0, 0, 0, ZoneOffset.UTC);
        EventResponse created = new EventResponse(
                eventId, "EVT-CON-1", "Symphony Live", "Evening gala", "Grand Hall",
                EventCategory.CONCERT, date, new BigDecimal("75.00"), 200, 200, false, false, date, date
        );
        when(eventService.createEvent(any(), any())).thenReturn(created);
        when(eventService.updateEvent(eq(eventId), any())).thenReturn(created);
        when(eventService.addSeats(eq(eventId), any())).thenReturn(new EventResponse(
                eventId, "EVT-CON-1", "Symphony Live", "Evening gala", "Grand Hall",
                EventCategory.CONCERT, date, new BigDecimal("75.00"), 250, 250, false, false, date, date
        ));

        mockMvc.perform(post("/api/events")
                        .with(authentication(authAs(Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventCode": "EVT-CON-1",
                                  "name": "Symphony Live",
                                  "description": "Evening gala",
                                  "venue": "Grand Hall",
                                  "category": "concert",
                                  "eventDateTime": "2027-02-01T19:00:00Z",
                                  "ticketPrice": 75.00,
                                  "seatsAvailable": 200
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("CONCERT"))
                .andExpect(jsonPath("$.seatsAvailable").value(200));

        mockMvc.perform(put("/api/events/{id}", eventId)
                        .with(authentication(authAs(Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "eventCode": "EVT-CON-1",
                                  "name": "Symphony Live",
                                  "venue": "Grand Hall",
                                  "category": "CONCERT",
                                  "eventDateTime": "2027-02-01T19:00:00Z",
                                  "ticketPrice": 75.00,
                                  "seatsAvailable": 200
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/events/{id}/add-seats", eventId)
                        .with(authentication(authAs(Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seats\": 50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seatsAvailable").value(250));

        mockMvc.perform(delete("/api/events/{id}", eventId)
                        .with(authentication(authAs(Role.ADMIN))))
                .andExpect(status().isNoContent());
    }

    @Test
    void rejectsNonAdminAddSeatsAndInvalidSeatCounts() throws Exception {
        UUID eventId = UUID.randomUUID();

        mockMvc.perform(post("/api/events/{id}/add-seats", eventId)
                        .with(authentication(authAs(Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seats\": 50}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/events/{id}/add-seats", eventId)
                        .with(authentication(authAs(Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seats\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.seats").exists());
    }

    @Test
    void allowsAuthenticatedUserToListAndSearchUpcomingEvents() throws Exception {
        UUID eventId = UUID.randomUUID();
        OffsetDateTime date = OffsetDateTime.of(2027, 2, 1, 19, 0, 0, 0, ZoneOffset.UTC);
        EventResponse event = new EventResponse(
                eventId, "EVT-CON-1", "Symphony Live", "Evening gala", "Grand Hall",
                EventCategory.CONCERT, date, new BigDecimal("75.00"), 200, 200, false, false, date, date
        );
        PageResponse<EventResponse> page = new PageResponse<>(List.of(event), 0, 12, 1, 1, true, true);
        when(eventService.listUpcomingEvents(any())).thenReturn(page);
        when(eventService.searchUpcomingEvents(any(), any())).thenReturn(page);

        mockMvc.perform(get("/api/events"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/events").with(authentication(authAs(Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].eventCode").value("EVT-CON-1"));

        mockMvc.perform(get("/api/events/search")
                        .param("name", "Symphony")
                        .param("category", "concert")
                        .param("minPrice", "50")
                        .param("maxPrice", "100")
                        .with(authentication(authAs(Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Symphony Live"));

        mockMvc.perform(get("/api/events/search")
                        .param("dateFrom", "2026-12-20")
                        .param("dateTo", "2026-12-30")
                        .with(authentication(authAs(Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].eventCode").value("EVT-CON-1"));
    }
}
