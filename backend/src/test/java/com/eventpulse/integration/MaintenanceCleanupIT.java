package com.eventpulse.integration;

import com.eventpulse.modules.auth.domain.RefreshToken;
import com.eventpulse.modules.auth.domain.Role;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.auth.repository.RefreshTokenRepository;
import com.eventpulse.modules.auth.repository.UserRepository;
import com.eventpulse.modules.auth.service.AuthMaintenanceService;
import com.eventpulse.modules.booking.domain.Booking;
import com.eventpulse.modules.booking.domain.BookingIdempotencyKey;
import com.eventpulse.modules.booking.repository.BookingIdempotencyKeyRepository;
import com.eventpulse.modules.booking.repository.BookingRepository;
import com.eventpulse.modules.booking.service.BookingMaintenanceService;
import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.domain.EventCategory;
import com.eventpulse.modules.event.repository.EventRepository;
import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class MaintenanceCleanupIT {

    @Autowired
    private AuthMaintenanceService authMaintenanceService;

    @Autowired
    private BookingMaintenanceService bookingMaintenanceService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingIdempotencyKeyRepository idempotencyKeyRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Clock clock;

    @Test
    void purgesOnlyExpiredAndStaleRevokedTokensWhilePreservingRecentReuseHistoryAndActiveSessions() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        User user = userRepository.save(new User(
                "Cleanup User",
                "cleanup-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));

        RefreshToken expiredToken = new RefreshToken(
                user, "hash-expired-" + UUID.randomUUID(), now.minusMinutes(5), now.minusDays(8)
        );
        RefreshToken staleRevoked = new RefreshToken(
                user, "hash-stale-revoked-" + UUID.randomUUID(), now.plusDays(5), now.minusDays(2)
        );
        staleRevoked.revoke(now.minusHours(25));

        RefreshToken recentRevoked = new RefreshToken(
                user, "hash-recent-revoked-" + UUID.randomUUID(), now.plusDays(5), now.minusHours(3)
        );
        recentRevoked.revoke(now.minusHours(2));

        RefreshToken activeToken = new RefreshToken(
                user, "hash-active-" + UUID.randomUUID(), now.plusDays(6), now.minusMinutes(10)
        );

        refreshTokenRepository.save(expiredToken);
        refreshTokenRepository.save(staleRevoked);
        refreshTokenRepository.save(recentRevoked);
        refreshTokenRepository.save(activeToken);

        int purged = authMaintenanceService.purgeStaleRefreshTokens();
        assertThat(purged).isGreaterThanOrEqualTo(2);

        assertThat(refreshTokenRepository.findById(expiredToken.getId())).isEmpty();
        assertThat(refreshTokenRepository.findById(staleRevoked.getId())).isEmpty();
        assertThat(refreshTokenRepository.findById(recentRevoked.getId())).isPresent();
        assertThat(refreshTokenRepository.findById(activeToken.getId())).isPresent();
    }

    @Test
    void purgesExpiredIdempotencyKeysAndPreservesUnexpiredKeys() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        User user = userRepository.save(new User(
                "Idem Cleanup User",
                "idem-clean-" + UUID.randomUUID() + "@eventpulse.dev",
                passwordEncoder.encode("Pass1234!"),
                Role.USER
        ));
        Event event = eventRepository.save(new Event(
                "EVT-CLN-" + UUID.randomUUID().toString().substring(0, 6),
                "Cleanup Test Event",
                null,
                "Arena",
                EventCategory.CONFERENCE,
                now.plusDays(12),
                new BigDecimal("40.00"),
                10,
                user.getId()
        ));
        Booking booking = bookingRepository.save(new Booking(
                "BK-2026-CLN1-" + UUID.randomUUID().toString().substring(0, 5).toUpperCase(),
                user,
                event,
                1,
                new BigDecimal("40.00"),
                now
        ));

        BookingIdempotencyKey expiredKey = idempotencyKeyRepository.save(new BookingIdempotencyKey(
                user.getId(), "exp-" + UUID.randomUUID(), event.getId(), 1, booking,
                now.minusHours(25), now.minusMinutes(1)
        ));
        BookingIdempotencyKey activeKey = idempotencyKeyRepository.save(new BookingIdempotencyKey(
                user.getId(), "act-" + UUID.randomUUID(), event.getId(), 1, booking,
                now.minusMinutes(5), now.plusHours(23)
        ));

        int purged = bookingMaintenanceService.purgeExpiredIdempotencyKeys();
        assertThat(purged).isGreaterThanOrEqualTo(1);

        assertThat(idempotencyKeyRepository.findById(expiredKey.getId())).isEmpty();
        assertThat(idempotencyKeyRepository.findById(activeKey.getId())).isPresent();
    }
}
