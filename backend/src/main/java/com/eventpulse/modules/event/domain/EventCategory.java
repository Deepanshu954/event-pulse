package com.eventpulse.modules.event.domain;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Locale;

public enum EventCategory {
    CONCERT,
    CONFERENCE,
    SPORTS,
    THEATRE,
    WORKSHOP,
    FESTIVAL,
    OTHER;

    @JsonCreator
    public static EventCategory fromString(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return EventCategory.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Invalid category '" + value + "'. Supported values: CONCERT, CONFERENCE, SPORTS, THEATRE, WORKSHOP, FESTIVAL, OTHER."
            );
        }
    }
}
