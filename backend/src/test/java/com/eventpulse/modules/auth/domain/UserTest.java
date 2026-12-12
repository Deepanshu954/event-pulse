package com.eventpulse.modules.auth.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class UserTest {

    @Test
    void locksUserAfterMaxFailedAttemptsAndResetsAfterSuccess() {
        User user = new User("Alice", "alice@eventpulse.dev", "$2a$12$hash", Role.USER);
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 12, 10, 0, 0, 0, ZoneOffset.UTC);

        for (int i = 0; i < 4; i++) {
            user.recordFailedLogin(now, 5, Duration.ofMinutes(15));
            assertThat(user.isLocked(now)).isFalse();
        }

        user.recordFailedLogin(now, 5, Duration.ofMinutes(15));
        assertThat(user.isLocked(now)).isTrue();
        assertThat(user.isLocked(now.plusMinutes(14))).isTrue();
        assertThat(user.isLocked(now.plusMinutes(16))).isFalse();

        user.resetLoginFailures();
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
    }
}
