package com.eventpulse.modules.booking.repository;

import com.eventpulse.modules.booking.domain.Booking;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @EntityGraph(attributePaths = {"event"})
    @Query("SELECT b FROM Booking b WHERE b.user.id = :userId")
    Page<Booking> findByUserIdWithEvent(@Param("userId") UUID userId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints({
            @QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000")
    })
    @Query("""
            SELECT b
            FROM Booking b
            JOIN FETCH b.user
            JOIN FETCH b.event
            WHERE b.id = :id
            """)
    Optional<Booking> findWithUserAndEventByIdForUpdate(@Param("id") UUID id);

    @Query(value = "SELECT nextval('booking_reference_seq')", nativeQuery = true)
    long nextBookingSequence();

    @Query("""
            SELECT COUNT(b),
                   COALESCE(SUM(b.tickets), 0),
                   COALESCE(SUM(b.totalPrice), 0)
            FROM Booking b
            WHERE b.user.id = :userId
              AND b.status = com.eventpulse.modules.booking.domain.BookingStatus.CONFIRMED
            """)
    List<Object[]> summarizeConfirmedByUserIdRaw(@Param("userId") UUID userId);
}
