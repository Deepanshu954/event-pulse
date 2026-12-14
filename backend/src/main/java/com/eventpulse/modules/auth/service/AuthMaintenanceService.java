package com.eventpulse.modules.auth.service;

import com.eventpulse.modules.auth.repository.RefreshTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * Periodically reaps expired refresh tokens and long-revoked token history so the
 * {@code refresh_tokens} table remains bounded while preserving short-term reuse detection.
 */
@Service
public class AuthMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(AuthMaintenanceService.class);
    static final Duration REVOKED_TOKEN_RETENTION = Duration.ofHours(24);

    private final RefreshTokenRepository refreshTokenRepository;
    private final Clock clock;

    public AuthMaintenanceService(RefreshTokenRepository refreshTokenRepository, Clock clock) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.cleanup.interval-ms:3600000}")
    @Transactional(rollbackFor = Exception.class)
    public int purgeStaleRefreshTokens() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime revokedCutoff = now.minus(REVOKED_TOKEN_RETENTION);
        int deleted = refreshTokenRepository.deleteExpiredOrStaleRevoked(now, revokedCutoff);
        if (deleted > 0) {
            log.info("Purged {} expired or stale revoked refresh token(s)", deleted);
        }
        return deleted;
    }
}
