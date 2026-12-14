package com.eventpulse.modules.event.repository;

import com.eventpulse.modules.event.domain.Event;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID>, JpaSpecificationExecutor<Event> {

    @Query("""
            SELECT (COUNT(e) > 0)
            FROM Event e
            WHERE e.deletedAt IS NULL AND UPPER(e.eventCode) = UPPER(:eventCode)
            """)
    boolean existsActiveByEventCode(@Param("eventCode") String eventCode);

    @Query("""
            SELECT (COUNT(e) > 0)
            FROM Event e
            WHERE e.deletedAt IS NULL AND UPPER(e.eventCode) = UPPER(:eventCode) AND e.id <> :id
            """)
    boolean existsActiveByEventCodeAndIdNot(@Param("eventCode") String eventCode, @Param("id") UUID id);

    @Query("""
            SELECT e
            FROM Event e
            WHERE e.id = :id AND e.deletedAt IS NULL
            """)
    Optional<Event> findActiveById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints({
            @QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000")
    })
    @Query("""
            SELECT e
            FROM Event e
            WHERE e.id = :id AND e.deletedAt IS NULL
            """)
    Optional<Event> findActiveByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT e
            FROM Event e
            WHERE e.deletedAt IS NULL AND e.eventDateTime > :now
            """)
    Page<Event> findAllUpcoming(@Param("now") OffsetDateTime now, Pageable pageable);

    @Query("""
            SELECT e
            FROM Event e
            WHERE e.deletedAt IS NULL
            """)
    Page<Event> findAllActive(Pageable pageable);

    @Query("""
            SELECT COUNT(e),
                   COALESCE(SUM(e.seatsAvailable), 0),
                   COALESCE(SUM(CASE WHEN e.seatsAvailable = 0 THEN 1 ELSE 0 END), 0)
            FROM Event e
            WHERE e.deletedAt IS NULL
              AND (:includePast = true OR e.eventDateTime > :now)
            """)
    List<Object[]> summarizeActiveEventsRaw(@Param("includePast") boolean includePast, @Param("now") OffsetDateTime now);
}
