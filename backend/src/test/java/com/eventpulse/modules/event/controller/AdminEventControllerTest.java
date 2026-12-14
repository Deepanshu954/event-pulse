package com.eventpulse.modules.event.controller;

import com.eventpulse.common.config.ClockConfig;
import com.eventpulse.common.dto.PageResponse;
import com.eventpulse.common.exception.GlobalExceptionHandler;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.security.AuthRateLimitFilter;
import com.eventpulse.modules.auth.security.AuthenticatedUser;
import com.eventpulse.modules.auth.security.JwtAuthenticationFilter;
import com.eventpulse.modules.auth.security.JwtService;
import com.eventpulse.modules.auth.security.RestAccessDeniedHandler;
import com.eventpulse.modules.auth.security.RestAuthenticationEntryPoint;
import com.eventpulse.modules.auth.security.SecurityConfig;
import com.eventpulse.modules.event.dto.AdminEventSummaryResponse;
import com.eventpulse.modules.event.service.EventService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminEventController.class)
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
class AdminEventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

    private UsernamePasswordAuthenticationToken authAs(Role role) {
        AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), "admin@eventpulse.dev", "Admin", role);
        return new UsernamePasswordAuthenticationToken(principal, null, principal.authorities());
    }

    @Test
    void restrictsAdminEventEndpointsToAdminRoleAndReturnsSummary() throws Exception {
        when(eventService.listEventsForAdmin(eq(true), any()))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0, true, true));
        when(eventService.summarizeEventsForAdmin(true))
                .thenReturn(new AdminEventSummaryResponse(12L, 480L, 2L));

        mockMvc.perform(get("/api/admin/events").with(authentication(authAs(Role.USER))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/events/summary").with(authentication(authAs(Role.USER))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/events").with(authentication(authAs(Role.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/admin/events/summary?includePast=true").with(authentication(authAs(Role.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvents").value(12))
                .andExpect(jsonPath("$.totalAvailableSeats").value(480))
                .andExpect(jsonPath("$.soldOutEvents").value(2));
    }
}
