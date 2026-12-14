package com.eventpulse.modules.event.domain;

import com.eventpulse.common.exception.BusinessConflictException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventTest {

    @Test
    void normalizesEventCodeAndManagesSeatCapacityInvariants() {
        OffsetDateTime eventDate = OffsetDateTime.of(2027, 1, 15, 19, 0, 0, 0, ZoneOffset.UTC);
        Event event = new Event(
                " evt-jazz-27 ",
                "Midnight Jazz",
                "Live Quartet",
                "Blue Note Hall",
                EventCategory.CONCERT,
                eventDate,
                new BigDecimal("49.50"),
                100,
                UUID.randomUUID()
        );

        assertThat(event.getEventCode()).isEqualTo("EVT-JAZZ-27");
        assertThat(event.getSeatsAvailable()).isEqualTo(100);
        assertThat(event.getTotalSeats()).isEqualTo(100);

        event.reserveSeats(4);
        assertThat(event.getSeatsAvailable()).isEqualTo(96);

        event.releaseSeats(2);
        assertThat(event.getSeatsAvailable()).isEqualTo(98);

        event.addSeats(20);
        assertThat(event.getSeatsAvailable()).isEqualTo(118);
        assertThat(event.getTotalSeats()).isEqualTo(120);
    }

    @Test
    void rejectsOversellingOrNegativeSeatOperations() {
        OffsetDateTime eventDate = OffsetDateTime.of(2027, 1, 15, 19, 0, 0, 0, ZoneOffset.UTC);
        Event event = new Event(
                "EVT-CONF-1",
                "Craft Conf",
                null,
                "Pune Hub",
                EventCategory.CONFERENCE,
                eventDate,
                new BigDecimal("199.00"),
                5,
                UUID.randomUUID()
        );

        assertThatThrownBy(() -> event.reserveSeats(6))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("Only 5 seat");
        assertThat(event.getSeatsAvailable()).isEqualTo(5);

        assertThatThrownBy(() -> event.reserveSeats(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> event.addSeats(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> event.addSeats(Integer.MAX_VALUE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum");
        assertThatThrownBy(() -> event.releaseSeats(Integer.MAX_VALUE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maximum");
    }

    @Test
    void preventsReplacingInventoryWithActiveBookingsAndPreventsReleasingPastCapacity() {
        OffsetDateTime eventDate = OffsetDateTime.of(2027, 1, 15, 19, 0, 0, 0, ZoneOffset.UTC);
        Event event = new Event(
                "EVT-INV-1",
                "Inventory Guarded",
                null,
                "Main Hall",
                EventCategory.THEATRE,
                eventDate,
                new BigDecimal("35.00"),
                10,
                UUID.randomUUID()
        );

        event.reserveSeats(4);
        assertThat(event.getBookedSeatsCount()).isEqualTo(4);

        event.updateMetadata("EVT-INV-1", "Renamed Title", "Notes", "Side Hall", EventCategory.THEATRE, eventDate.plusDays(1), new BigDecimal("40.00"));
        assertThat(event.getSeatsAvailable()).isEqualTo(6);
        assertThat(event.getTotalSeats()).isEqualTo(10);

        assertThatThrownBy(() -> event.resetUnbookedCapacity(10))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("4 booked seat(s) exist");

        assertThatThrownBy(() -> event.releaseSeats(5))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("beyond total event capacity");
    }
}
