package com.eventpulse.modules.event.repository;

import com.eventpulse.modules.event.domain.Event;
import com.eventpulse.modules.event.dto.EventSearchCriteria;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class EventSpecifications {

    private EventSpecifications() {
    }

    public static Specification<Event> searchUpcoming(EventSearchCriteria criteria, OffsetDateTime now) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.isNull(root.get("deletedAt")));
            predicates.add(cb.greaterThan(root.get("eventDateTime"), now));

            if (criteria != null) {
                if (hasText(criteria.name())) {
                    predicates.add(cb.like(cb.lower(root.get("name")), toContainsLikePattern(criteria.name()), '\\'));
                }
                if (hasText(criteria.venue())) {
                    predicates.add(cb.like(cb.lower(root.get("venue")), toContainsLikePattern(criteria.venue()), '\\'));
                }
                if (criteria.category() != null) {
                    predicates.add(cb.equal(root.get("category"), criteria.category()));
                }
                if (criteria.dateFrom() != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("eventDateTime"), criteria.dateFrom()));
                }
                if (criteria.dateTo() != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("eventDateTime"), criteria.dateTo()));
                }
                if (criteria.minPrice() != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("ticketPrice"), criteria.minPrice()));
                }
                if (criteria.maxPrice() != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("ticketPrice"), criteria.maxPrice()));
                }
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String toContainsLikePattern(String rawInput) {
        String escaped = rawInput.trim()
                .toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
