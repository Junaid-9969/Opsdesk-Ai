package com.opsdesk.analytics.service;

import com.opsdesk.common.error.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * The calendar days (UTC, both ends inclusive) a ticket report covers. At most {@value #MAX_DAYS} days, so one request
 * cannot read the whole ticket table by accident.
 */
public record ReportRange(LocalDate from, LocalDate to) {

    public static final int MAX_DAYS = 366;
    public static final int DEFAULT_DAYS = 30;

    /** Missing {@code to} means today; missing {@code from} means {@value #DEFAULT_DAYS} days ending on {@code to}. */
    public static ReportRange of(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1L);
        if (end.isBefore(start)) {
            throw ApiException.validation("to", "The end date must not be before the start date.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw ApiException.validation("from", "A report can cover at most " + MAX_DAYS + " days.");
        }
        return new ReportRange(start, end);
    }

    /** First instant of the first day. */
    public Instant start() {
        return from.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** First instant after the last day. */
    public Instant endExclusive() {
        return to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    public String fileName() {
        return "tickets-" + from + "_" + to + ".csv";
    }
}
