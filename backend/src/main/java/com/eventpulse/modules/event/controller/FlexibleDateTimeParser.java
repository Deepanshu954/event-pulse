package com.eventpulse.modules.event.controller;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

public final class FlexibleDateTimeParser {

    private FlexibleDateTimeParser() {
    }

    public static OffsetDateTime parse(String rawValue, boolean endOfDayIfDateOnly) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        String trimmed = rawValue.trim();
        try {
            return OffsetDateTime.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            try {
                LocalDate date = LocalDate.parse(trimmed);
                return endOfDayIfDateOnly
                        ? date.atTime(23, 59, 59, 999_999_000).atOffset(ZoneOffset.UTC)
                        : date.atStartOfDay().atOffset(ZoneOffset.UTC);
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException(
                        "Invalid date/time format '" + rawValue + "'. Expected ISO-8601 date-time or YYYY-MM-DD."
                );
            }
        }
    }
}
