package com.opsdesk.analytics.service;

import com.opsdesk.common.error.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * The reporting window: the last {@code days} calendar days in UTC <b>including today</b>. A 30-day period on the 30th
 * starts at 00:00 UTC on the 1st, so charts always show exactly {@code days} columns, today being the last one.
 */
public record Period(int days, Instant start, Instant now) {

    public static final int MIN_DAYS = 7;
    public static final int MAX_DAYS = 90;
    public static final int DEFAULT_DAYS = 30;

    public static Period of(Integer requestedDays, Instant now) {
        int days = requestedDays == null ? DEFAULT_DAYS : requestedDays;
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw ApiException.validation("days", "Choose a period between " + MIN_DAYS + " and " + MAX_DAYS + " days.");
        }
        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
        return new Period(days, today.minusDays(days - 1L).atStartOfDay(ZoneOffset.UTC).toInstant(), now);
    }

    public LocalDate firstDay() {
        return start.atZone(ZoneOffset.UTC).toLocalDate();
    }

    public LocalDate lastDay() {
        return now.atZone(ZoneOffset.UTC).toLocalDate();
    }

    /** Midnight (UTC) after today: the exclusive upper bound of every "in the period" condition. */
    public Instant endExclusive() {
        return lastDay().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** Every day of the period, oldest first. */
    public List<LocalDate> dates() {
        List<LocalDate> dates = new ArrayList<>(days);
        for (LocalDate day = firstDay(); !day.isAfter(lastDay()); day = day.plusDays(1)) {
            dates.add(day);
        }
        return dates;
    }
}
