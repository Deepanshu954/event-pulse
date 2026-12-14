package com.eventpulse.integration;

import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.dto.AuthResponse;
import com.eventpulse.modules.auth.dto.LoginRequest;
import com.eventpulse.modules.auth.dto.RegisterRequest;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.booking.dto.BookTicketsRequest;
import com.eventpulse.modules.booking.dto.BookingResponse;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.dto.AddSeatsRequest;
import com.eventpulse.modules.event.dto.CreateEventRequest;
import com.eventpulse.modules.event.dto.EventResponse;
import com.eventpulse.modules.event.dto.UpdateEventRequest;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class EventPulseE2EJourneyIT {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private HttpHeaders bearerHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    @Test
    void fullStackTicketBookingJourneyEnforcesRbacSearchBookingCancellationAndSoftDelete() {
        String adminEmail = "admin-" + UUID.randomUUID() + "@eventpulse.dev";
        userRepository.save(new User("Admin User", adminEmail, passwordEncoder.encode("AdminPass123!"), Role.ADMIN));

        ResponseEntity<AuthResponse> adminLogin = restTemplate.postForEntity(
                "/api/auth/login",
                new LoginRequest(adminEmail, "AdminPass123!"),
                AuthResponse.class
        );
        assertThat(adminLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        String adminToken = adminLogin.getBody().accessToken();

        String attendeeEmail = "user-" + UUID.randomUUID() + "@eventpulse.dev";
        ResponseEntity<AuthResponse> userRegister = restTemplate.postForEntity(
                "/api/auth/register",
                new RegisterRequest("Attendee Jane", attendeeEmail, "UserPass123!"),
                AuthResponse.class
        );
        assertThat(userRegister.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String userToken = userRegister.getBody().accessToken();

        // Attendee cannot create event
        CreateEventRequest createRequest = new CreateEventRequest(
                "EVT-E2E-101",
                "E2E Symphony Night",
                "Full lifecycle integration test event",
                "Grand Civic Hall",
                EventCategory.CONCERT,
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(9),
                new BigDecimal("80.00"),
                10
        );
        ResponseEntity<String> forbiddenCreate = restTemplate.exchange(
                "/api/events",
                HttpMethod.POST,
                new HttpEntity<>(createRequest, bearerHeaders(userToken)),
                String.class
        );
        assertThat(forbiddenCreate.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        // Admin creates event
        ResponseEntity<EventResponse> createdEvent = restTemplate.exchange(
                "/api/events",
                HttpMethod.POST,
                new HttpEntity<>(createRequest, bearerHeaders(adminToken)),
                EventResponse.class
        );
        assertThat(createdEvent.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID eventId = createdEvent.getBody().id();

        // Duplicate event code rejected with 409
        ResponseEntity<String> duplicateCreate = restTemplate.exchange(
                "/api/events",
                HttpMethod.POST,
                new HttpEntity<>(createRequest, bearerHeaders(adminToken)),
                String.class
        );
        assertThat(duplicateCreate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Attendee searches events
        ResponseEntity<Map> searchResponse = restTemplate.exchange(
                "/api/events/search?name=Symphony&category=concert&minPrice=50&maxPrice=120",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userToken)),
                Map.class
        );
        assertThat(searchResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Integer) searchResponse.getBody().get("totalElements")).isGreaterThanOrEqualTo(1);

        // Attendee books 3 tickets with Idempotency-Key -> seats drop from 10 to 7
        String idempotencyKey = "e2e-book-" + eventId;
        HttpHeaders idempotentHeaders = bearerHeaders(userToken);
        idempotentHeaders.set("Idempotency-Key", idempotencyKey);

        ResponseEntity<BookingResponse> bookRes = restTemplate.exchange(
                "/api/events/{id}/book",
                HttpMethod.POST,
                new HttpEntity<>(new BookTicketsRequest(3), idempotentHeaders),
                BookingResponse.class,
                eventId
        );
        assertThat(bookRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(bookRes.getBody().totalPrice()).isEqualByComparingTo("240.00");
        UUID bookingId = bookRes.getBody().id();

        // Retrying with the exact same Idempotency-Key replays the original booking without extra seat deduction
        ResponseEntity<BookingResponse> replayRes = restTemplate.exchange(
                "/api/events/{id}/book",
                HttpMethod.POST,
                new HttpEntity<>(new BookTicketsRequest(3), idempotentHeaders),
                BookingResponse.class,
                eventId
        );
        assertThat(replayRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(replayRes.getHeaders().getFirst("X-Idempotency-Replayed")).isEqualTo("true");
        assertThat(replayRes.getBody().id()).isEqualTo(bookingId);

        // Reusing Idempotency-Key with a different payload returns 409 Conflict
        ResponseEntity<String> mismatchReplay = restTemplate.exchange(
                "/api/events/{id}/book",
                HttpMethod.POST,
                new HttpEntity<>(new BookTicketsRequest(1), idempotentHeaders),
                String.class,
                eventId
        );
        assertThat(mismatchReplay.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        ResponseEntity<EventResponse> afterBook = restTemplate.exchange(
                "/api/events/{id}",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userToken)),
                EventResponse.class,
                eventId
        );
        assertThat(afterBook.getBody().seatsAvailable()).isEqualTo(7);

        // Verify server-wide admin & attendee summary endpoints on live PostgreSQL
        ResponseEntity<Map> adminSummary = restTemplate.exchange(
                "/api/admin/events/summary?includePast=true",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(adminToken)),
                Map.class
        );
        assertThat(adminSummary.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) adminSummary.getBody().get("totalEvents")).longValue()).isGreaterThanOrEqualTo(1L);

        ResponseEntity<Map> userSummary = restTemplate.exchange(
                "/api/bookings/me/summary",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userToken)),
                Map.class
        );
        assertThat(userSummary.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((Number) userSummary.getBody().get("confirmedOrders")).longValue()).isEqualTo(1L);
        assertThat(((Number) userSummary.getBody().get("activeTicketsHeld")).longValue()).isEqualTo(3L);

        // Admin edits metadata while bookings exist -> preserves 7/10 seats; overwriting seats returns 409
        EventResponse current = afterBook.getBody();
        ResponseEntity<EventResponse> metadataEditRes = restTemplate.exchange(
                "/api/events/{id}",
                HttpMethod.PUT,
                new HttpEntity<>(
                        new UpdateEventRequest(
                                current.eventCode(),
                                current.name() + " (Updated)",
                                current.description(),
                                current.venue(),
                                current.category(),
                                current.eventDateTime(),
                                current.ticketPrice(),
                                null
                        ),
                        bearerHeaders(adminToken)
                ),
                EventResponse.class,
                eventId
        );
        assertThat(metadataEditRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(metadataEditRes.getBody().seatsAvailable()).isEqualTo(7);
        assertThat(metadataEditRes.getBody().totalSeats()).isEqualTo(10);

        ResponseEntity<String> overwriteSeatsRes = restTemplate.exchange(
                "/api/events/{id}",
                HttpMethod.PUT,
                new HttpEntity<>(
                        new UpdateEventRequest(
                                current.eventCode(),
                                current.name(),
                                current.description(),
                                current.venue(),
                                current.category(),
                                current.eventDateTime(),
                                current.ticketPrice(),
                                10
                        ),
                        bearerHeaders(adminToken)
                ),
                String.class,
                eventId
        );
        assertThat(overwriteSeatsRes.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        // Admin adds 25 seats -> 32 available
        ResponseEntity<EventResponse> afterAddSeats = restTemplate.exchange(
                "/api/events/{id}/add-seats",
                HttpMethod.POST,
                new HttpEntity<>(new AddSeatsRequest(25), bearerHeaders(adminToken)),
                EventResponse.class,
                eventId
        );
        assertThat(afterAddSeats.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterAddSeats.getBody().seatsAvailable()).isEqualTo(32);

        // Attendee cancels booking -> seats return to 35
        ResponseEntity<BookingResponse> cancelRes = restTemplate.exchange(
                "/api/bookings/{id}/cancel",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userToken)),
                BookingResponse.class,
                bookingId
        );
        assertThat(cancelRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cancelRes.getBody().cancellable()).isFalse();

        ResponseEntity<EventResponse> afterCancel = restTemplate.exchange(
                "/api/events/{id}",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userToken)),
                EventResponse.class,
                eventId
        );
        assertThat(afterCancel.getBody().seatsAvailable()).isEqualTo(35);

        // Admin soft-deletes event -> GET event returns 404, while GET /api/bookings/me preserves historical record
        ResponseEntity<Void> deleteRes = restTemplate.exchange(
                "/api/events/{id}",
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(adminToken)),
                Void.class,
                eventId
        );
        assertThat(deleteRes.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> deletedGet = restTemplate.exchange(
                "/api/events/{id}",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userToken)),
                String.class,
                eventId
        );
        assertThat(deletedGet.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        ResponseEntity<Map> myBookings = restTemplate.exchange(
                "/api/bookings/me",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userToken)),
                Map.class
        );
        assertThat(myBookings.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Integer) myBookings.getBody().get("totalElements")).isEqualTo(1);
    }
}
