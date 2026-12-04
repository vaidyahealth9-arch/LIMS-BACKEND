package com.halo.lims.util;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Shared UTC date-range conversion helpers for JPA Specifications and queries.
 */
public final class DateRangeUtils {

    private DateRangeUtils() {
    }

    public static OffsetDateTime toStartOfDayUtc(LocalDate date) {
        return date == null ? null : date.atStartOfDay().atOffset(ZoneOffset.UTC);
    }

    public static OffsetDateTime toEndOfDayUtc(LocalDate date) {
        return date == null ? null : date.atTime(LocalTime.MAX).atOffset(ZoneOffset.UTC);
    }
}
