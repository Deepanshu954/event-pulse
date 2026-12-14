package com.eventpulse.modules.booking.dto;

import java.math.BigDecimal;

public record BookingSummaryResponse(
        long confirmedOrders,
        long activeTicketsHeld,
        BigDecimal totalConfirmedSpend
) {
}
