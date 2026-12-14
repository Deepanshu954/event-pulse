package com.eventpulse.modules.booking.service;

import com.eventpulse.modules.booking.dto.BookingResponse;

public record BookingResult(
        BookingResponse booking,
        boolean replayed
) {
}
