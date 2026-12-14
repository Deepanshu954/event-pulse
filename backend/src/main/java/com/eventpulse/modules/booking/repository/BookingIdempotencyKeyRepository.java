package com.eventpulse.modules.booking.repository;

import com.eventpulse.modules.booking.domain.BookingIdempotencyKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface BookingIdempotencyKeyRepository extends JpaRepository<BookingIdempotencyKey, UUID> {

    @Query("""
            SELECT bik
            FROM BookingIdempotencyKey bik
            JOIN FETCH bik.booking b
            JOIN FETCH b.event
            WHERE bik.userId = :userId
              AND bik.idempotencyKey = :idempotencyKey
            """)
    Optional<BookingIdempotencyKey> findWithBookingByUserIdAndIdempotencyKey(
            @Param("userId") UUID userId,
            @Param("idempotencyKey") String idempotencyKey
    );

    @Modifying
    @Query("DELETE FROM BookingIdempotencyKey bik WHERE bik.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") OffsetDateTime cutoff);
}
