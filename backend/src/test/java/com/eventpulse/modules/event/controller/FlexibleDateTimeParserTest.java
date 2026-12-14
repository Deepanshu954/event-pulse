package com.eventpulse.modules.event.controller;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FlexibleDateTimeParserTest {

    @Test
    void parsesIsoOffsetDateTimeAndDateOnlyStrings() {
        assertThat(FlexibleDateTimeParser.parse(null, false)).isNull();
        assertThat(FlexibleDateTimeParser.parse("   ", true)).isNull();

        OffsetDateTime exact = FlexibleDateTimeParser.parse("2026-12-20T18:30:00Z", false);
        assertThat(exact).isEqualTo(OffsetDateTime.of(2026, 12, 20, 18, 30, 0, 0, ZoneOffset.UTC));

        OffsetDateTime startOfDay = FlexibleDateTimeParser.parse("2026-12-20", false);
        assertThat(startOfDay).isEqualTo(OffsetDateTime.of(2026, 12, 20, 0, 0, 0, 0, ZoneOffset.UTC));

        OffsetDateTime endOfDay = FlexibleDateTimeParser.parse("2026-12-20", true);
        assertThat(endOfDay.getHour()).isEqualTo(23);
        assertThat(endOfDay.getMinute()).isEqualTo(59);
        assertThat(endOfDay.getSecond()).isEqualTo(59);
        assertThat(endOfDay.getNano()).isEqualTo(999_999_000);

        OffsetDateTime istMidnight = FlexibleDateTimeParser.parse("2026-12-20T23:59:59+05:30", true);
        assertThat(istMidnight.toInstant())
                .isEqualTo(OffsetDateTime.of(2026, 12, 20, 18, 29, 59, 0, ZoneOffset.UTC).toInstant());
    }

    @Test
    void rejectsMalformedDateStrings() {
        assertThatThrownBy(() -> FlexibleDateTimeParser.parse("12/20/2026", false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("YYYY-MM-DD");
    }
}
