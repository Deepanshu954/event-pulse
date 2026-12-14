package com.eventpulse.modules.booking.service;

import com.eventpulse.modules.booking.repository.BookingIdempotencyKeyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * Periodically purges expired entries from {@code booking_idempotency_keys} using the
 * {@code idx_booking_idempotency_expires_at} index.
 */
@Service
public class BookingMaintenanceService {

    private static final Logger log = LoggerFactory.getLogger(BookingMaintenanceService.class);

    private final BookingIdempotencyKeyRepository idempotencyKeyRepository;
    private final Clock clock;

    public BookingMaintenanceService(
            BookingIdempotencyKeyRepository idempotencyKeyRepository,
            Clock clock
    ) {
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.cleanup.interval-ms:3600000}")
    @Transactional(rollbackFor = Exception.class)
    public int purgeExpiredIdempotencyKeys() {
        OffsetDateTime cutoff = OffsetDateTime.now(clock);
        int deleted = idempotencyKeyRepository.deleteExpiredBefore(cutoff);
        if (deleted > 0) {
            log.info("Purged {} expired booking idempotency key(s)", deleted);
        }
        return deleted;
    }
}
