package com.opsdesk.sla.calc;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * The working time of a business calendar: a daily window {@code [start, end)} in the local time of an IANA zone, on
 * the given weekdays, except on holidays. The window never crosses midnight ({@code start < end}), which keeps every
 * calculation a simple walk over calendar days. A missing schedule (null where the API accepts one) means 24x7.
 */
public record WorkSchedule(ZoneId zone, LocalTime start, LocalTime end, Set<DayOfWeek> workDays, Set<LocalDate> holidays) {

    public WorkSchedule {
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("The working window must start before it ends.");
        }
        if (workDays == null || workDays.isEmpty()) {
            throw new IllegalArgumentException("At least one working day is required.");
        }
        workDays = Set.copyOf(EnumSet.copyOf(workDays));
        holidays = holidays == null ? Set.of() : Set.copyOf(holidays);
    }

    public boolean isWorkingDay(LocalDate date) {
        return workDays.contains(date.getDayOfWeek()) && !holidays.contains(date);
    }

    /** Start of the window on a local date. Around a DST change the instant moves with the clock, as people's clocks do. */
    public Instant windowStart(LocalDate date) {
        return ZonedDateTime.of(date, start, zone).toInstant();
    }

    public Instant windowEnd(LocalDate date) {
        return ZonedDateTime.of(date, end, zone).toInstant();
    }

    public LocalDate localDate(Instant instant) {
        return instant.atZone(zone).toLocalDate();
    }
}
