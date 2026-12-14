package com.eventpulse.modules.event.domain;

import com.eventpulse.common.domain.BaseEntity;
import com.eventpulse.common.exception.BusinessConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "events")
public class Event extends BaseEntity {

    @Column(name = "event_code", nullable = false, length = 40)
    private String eventCode;

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "venue", nullable = false, length = 180)
    private String venue;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 30)
    private EventCategory category;

    @Column(name = "event_date_time", nullable = false)
    private OffsetDateTime eventDateTime;

    @Column(name = "ticket_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal ticketPrice;

    @Column(name = "seats_available", nullable = false)
    private int seatsAvailable;

    @Column(name = "total_seats", nullable = false)
    private int totalSeats;

    @Column(name = "created_by", columnDefinition = "uuid")
    private UUID createdBy;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    protected Event() {
    }

    public Event(
            String eventCode,
            String name,
            String description,
            String venue,
            EventCategory category,
            OffsetDateTime eventDateTime,
            BigDecimal ticketPrice,
            int seatsAvailable,
            UUID createdBy
    ) {
        if (seatsAvailable < 0) {
            throw new IllegalArgumentException("Seats available cannot be negative.");
        }
        this.eventCode = normalizeCode(eventCode);
        this.name = Objects.requireNonNull(name, "name is required").trim();
        this.description = description != null && !description.isBlank() ? description.trim() : null;
        this.venue = Objects.requireNonNull(venue, "venue is required").trim();
        this.category = Objects.requireNonNull(category, "category is required");
        this.eventDateTime = Objects.requireNonNull(eventDateTime, "eventDateTime is required");
        this.ticketPrice = validatePrice(ticketPrice);
        this.seatsAvailable = seatsAvailable;
        this.totalSeats = seatsAvailable;
        this.createdBy = createdBy;
    }

    public static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Event code is required.");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }

    public void updateMetadata(
            String eventCode,
            String name,
            String description,
            String venue,
            EventCategory category,
            OffsetDateTime eventDateTime,
            BigDecimal ticketPrice
    ) {
        this.eventCode = normalizeCode(eventCode);
        this.name = Objects.requireNonNull(name, "name is required").trim();
        this.description = description != null && !description.isBlank() ? description.trim() : null;
        this.venue = Objects.requireNonNull(venue, "venue is required").trim();
        this.category = Objects.requireNonNull(category, "category is required");
        this.eventDateTime = Objects.requireNonNull(eventDateTime, "eventDateTime is required");
        this.ticketPrice = validatePrice(ticketPrice);
    }

    /**
     * Adjusts capacity only when no confirmed bookings are active against the event.
     */
    public void resetUnbookedCapacity(int newCapacity) {
        if (newCapacity < 0) {
            throw new IllegalArgumentException("Seats available cannot be negative.");
        }
        int bookedSeats = getBookedSeatsCount();
        if (bookedSeats > 0) {
            throw new BusinessConflictException(
                    "Cannot replace inventory while " + bookedSeats + " booked seat(s) exist. Use add-seats instead."
            );
        }
        this.seatsAvailable = newCapacity;
        this.totalSeats = newCapacity;
    }

    public int getBookedSeatsCount() {
        return Math.max(0, this.totalSeats - this.seatsAvailable);
    }

    public void reserveSeats(int tickets) {
        if (tickets < 1) {
            throw new IllegalArgumentException("Ticket count must be at least 1.");
        }
        if (this.seatsAvailable < tickets) {
            throw new BusinessConflictException(
                    "Only " + this.seatsAvailable + " seat(s) remaining for event '" + this.name + "'."
            );
        }
        this.seatsAvailable -= tickets;
    }

    public void releaseSeats(int tickets) {
        if (tickets < 1) {
            throw new IllegalArgumentException("Returned ticket count must be at least 1.");
        }
        int restored;
        try {
            restored = Math.addExact(this.seatsAvailable, tickets);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Seat count exceeds supported maximum.");
        }
        if (restored > this.totalSeats) {
            throw new BusinessConflictException("Cannot release seats beyond total event capacity.");
        }
        this.seatsAvailable = restored;
    }

    public void addSeats(int additionalSeats) {
        if (additionalSeats < 1) {
            throw new IllegalArgumentException("Seats to add must be at least 1.");
        }
        try {
            this.seatsAvailable = Math.addExact(this.seatsAvailable, additionalSeats);
            this.totalSeats = Math.addExact(this.totalSeats, additionalSeats);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Seat count exceeds supported maximum.");
        }
    }

    public void markDeleted(OffsetDateTime now) {
        if (this.deletedAt == null) {
            this.deletedAt = now;
        }
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean hasStarted(OffsetDateTime now) {
        return !eventDateTime.isAfter(now);
    }

    private BigDecimal validatePrice(BigDecimal price) {
        if (price == null || price.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Ticket price must be zero or positive.");
        }
        return price;
    }

    public String getEventCode() {
        return eventCode;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getVenue() {
        return venue;
    }

    public EventCategory getCategory() {
        return category;
    }

    public OffsetDateTime getEventDateTime() {
        return eventDateTime;
    }

    public BigDecimal getTicketPrice() {
        return ticketPrice;
    }

    public int getSeatsAvailable() {
        return seatsAvailable;
    }

    public int getTotalSeats() {
        return totalSeats;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getDeletedAt() {
        return deletedAt;
    }
}
