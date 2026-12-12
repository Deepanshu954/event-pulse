package com.eventpulse.modules.booking.domain;

import com.eventpulse.common.domain.BaseEntity;
import com.eventpulse.common.exception.BusinessConflictException;
import com.eventpulse.modules.auth.domain.User;
import com.eventpulse.modules.event.domain.Event;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Objects;

@Entity
@Table(name = "bookings")
public class Booking extends BaseEntity {

    @Column(name = "booking_reference", nullable = false, unique = true, length = 24)
    private String bookingReference;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "tickets", nullable = false)
    private int tickets;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "total_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalPrice;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BookingStatus status;

    @Column(name = "booked_at", nullable = false)
    private OffsetDateTime bookedAt;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    protected Booking() {
    }

    public Booking(
            String bookingReference,
            User user,
            Event event,
            int tickets,
            BigDecimal unitPrice,
            OffsetDateTime bookedAt
    ) {
        if (tickets < 1) {
            throw new IllegalArgumentException("Tickets must be at least 1.");
        }
        this.bookingReference = Objects.requireNonNull(bookingReference, "bookingReference is required");
        this.user = Objects.requireNonNull(user, "user is required");
        this.event = Objects.requireNonNull(event, "event is required");
        this.tickets = tickets;
        this.unitPrice = Objects.requireNonNull(unitPrice, "unitPrice is required");
        this.totalPrice = unitPrice.multiply(BigDecimal.valueOf(tickets));
        this.status = BookingStatus.CONFIRMED;
        this.bookedAt = Objects.requireNonNull(bookedAt, "bookedAt is required");
    }

    public void cancel(OffsetDateTime now) {
        if (this.status == BookingStatus.CANCELLED) {
            throw new BusinessConflictException("Booking has already been cancelled.");
        }
        if (this.event.hasStarted(now)) {
            throw new BusinessConflictException("Cannot cancel booking after the event has started.");
        }
        if (this.event.isDeleted()) {
            throw new BusinessConflictException("Cannot cancel booking for a removed event.");
        }
        this.status = BookingStatus.CANCELLED;
        this.cancelledAt = now;
    }

    public boolean isCancellable(OffsetDateTime now) {
        return this.status == BookingStatus.CONFIRMED
                && !this.event.isDeleted()
                && !this.event.hasStarted(now);
    }

    public String getBookingReference() {
        return bookingReference;
    }

    public User getUser() {
        return user;
    }

    public Event getEvent() {
        return event;
    }

    public int getTickets() {
        return tickets;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public OffsetDateTime getBookedAt() {
        return bookedAt;
    }

    public OffsetDateTime getCancelledAt() {
        return cancelledAt;
    }
}
