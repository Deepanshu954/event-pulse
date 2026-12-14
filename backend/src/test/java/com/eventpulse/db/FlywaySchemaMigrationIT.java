package com.eventpulse.db;

import com.eventpulse.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class FlywaySchemaMigrationIT {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void appliesAllCoreTablesFromFlywayMigration() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class
        );

        assertThat(tables).contains("users", "refresh_tokens", "events", "bookings", "booking_idempotency_keys");

        Long nextSeq = jdbcTemplate.queryForObject("SELECT nextval('booking_reference_seq')", Long.class);
        assertThat(nextSeq).isNotNull().isGreaterThanOrEqualTo(1000L);
    }

    @Test
    void enforcesCaseInsensitiveUniqueActiveEventCodeAndAllowsReuseAfterSoftDelete() {
        UUID activeEventId = UUID.randomUUID();
        UUID duplicateActiveId = UUID.randomUUID();
        UUID deletedEventId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        jdbcTemplate.update(
                """
                INSERT INTO events (id, event_code, name, venue, category, event_date_time, ticket_price, seats_available, total_seats, created_at, updated_at, version)
                VALUES (?, 'EVT-CONF-1', 'DevConf', 'Bengaluru', 'CONFERENCE', ?, 99.00, 100, 100, ?, ?, 0)
                """,
                activeEventId, now.plusDays(10), now, now
        );

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO events (id, event_code, name, venue, category, event_date_time, ticket_price, seats_available, total_seats, created_at, updated_at, version)
                VALUES (?, 'evt-conf-1', 'Duplicate', 'Mumbai', 'CONFERENCE', ?, 99.00, 50, 50, ?, ?, 0)
                """,
                duplicateActiveId, now.plusDays(12), now, now
        )).isInstanceOf(DataIntegrityViolationException.class);

        jdbcTemplate.update("UPDATE events SET deleted_at = ? WHERE id = ?", now, activeEventId);

        int inserted = jdbcTemplate.update(
                """
                INSERT INTO events (id, event_code, name, venue, category, event_date_time, ticket_price, seats_available, total_seats, created_at, updated_at, version)
                VALUES (?, 'EVT-CONF-1', 'DevConf Reloaded', 'Mumbai', 'CONFERENCE', ?, 120.00, 80, 80, ?, ?, 0)
                """,
                deletedEventId, now.plusDays(15), now, now
        );
        assertThat(inserted).isEqualTo(1);
    }

    @Test
    void enforcesDatabaseCheckConstraintsForSeatsAndPrices() {
        UUID badEventId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO events (id, event_code, name, venue, category, event_date_time, ticket_price, seats_available, total_seats, created_at, updated_at, version)
                VALUES (?, 'EVT-BAD-1', 'Negative Seats', 'Delhi', 'CONCERT', ?, 50.00, -1, 10, ?, ?, 0)
                """,
                badEventId, now.plusDays(3), now, now
        )).isInstanceOf(DataIntegrityViolationException.class);
    }
}
