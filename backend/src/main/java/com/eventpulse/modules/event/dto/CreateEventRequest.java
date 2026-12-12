package com.eventpulse.modules.event.dto;

import com.eventpulse.modules.event.domain.EventCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record CreateEventRequest(
        @NotBlank(message = "Event code is required")
        @Size(min = 2, max = 40, message = "Event code must be between 2 and 40 characters")
        String eventCode,

        @NotBlank(message = "Event name is required")
        @Size(min = 2, max = 180, message = "Event name must be between 2 and 180 characters")
        String name,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        @NotBlank(message = "Venue is required")
        @Size(min = 2, max = 180, message = "Venue must be between 2 and 180 characters")
        String venue,

        @NotNull(message = "Category is required")
        EventCategory category,

        @NotNull(message = "Event date and time is required")
        OffsetDateTime eventDateTime,

        @NotNull(message = "Ticket price is required")
        @DecimalMin(value = "0.00", message = "Ticket price cannot be negative")
        @Digits(integer = 10, fraction = 2, message = "Ticket price must have at most 10 integer digits and 2 decimals")
        BigDecimal ticketPrice,

        @NotNull(message = "Seats available is required")
        @Min(value = 1, message = "Initial seats available must be at least 1")
        @Max(value = 1_000_000, message = "Seats available cannot exceed 1,000,000")
        Integer seatsAvailable
) {
}
