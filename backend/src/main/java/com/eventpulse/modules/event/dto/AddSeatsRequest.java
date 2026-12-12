package com.eventpulse.modules.event.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record AddSeatsRequest(
        @NotNull(message = "Seats count is required")
        @Min(value = 1, message = "Seats to add must be at least 1")
        @Max(value = 1_000_000, message = "Seats to add cannot exceed 1,000,000")
        Integer seats
) {
}
