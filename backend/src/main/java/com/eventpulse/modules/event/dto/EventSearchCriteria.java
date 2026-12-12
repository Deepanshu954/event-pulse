package com.eventpulse.modules.event.dto;

import com.eventpulse.modules.event.domain.EventCategory;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record EventSearchCriteria(
        String name,
        String venue,
        EventCategory category,
        OffsetDateTime dateFrom,
        OffsetDateTime dateTo,
        BigDecimal minPrice,
        BigDecimal maxPrice
) {
}
