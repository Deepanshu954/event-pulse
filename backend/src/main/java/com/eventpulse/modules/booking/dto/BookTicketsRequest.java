package com.eventpulse.modules.booking.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record BookTicketsRequest(
        @NotNull(message = "Number of tickets is required")
        @Min(value = 1, message = "Number of tickets must be at least 1")
        Integer tickets
) {
}
