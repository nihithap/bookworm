package com.bookworm.platform.web;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;

/** The {@code from} and {@code to} query parameters are dates; the services filter on instants (UTC, both ends inclusive). */
public final class DateRanges {

    private DateRanges() {
    }

    /** @throws DomainException VALIDATION_FAILED when {@code from} is later than {@code to} */
    public static void requireOrdered(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw DomainException.of(ErrorCode.VALIDATION_FAILED, "from must not be later than to");
        }
    }

    /** Start of the day, or null. */
    public static Instant start(LocalDate day) {
        return day == null ? null : day.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** Last instant of the day, or null. */
    public static Instant end(LocalDate day) {
        return day == null ? null : day.atTime(LocalTime.MAX).toInstant(ZoneOffset.UTC);
    }
}
