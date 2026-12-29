package com.opsdesk.sla.calc;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Arithmetic on working time. Pure and deterministic: no clock, no I/O. A null schedule means 24x7, where business
 * minutes are simply minutes.
 *
 * <ul>
 *   <li>Working time is counted as real elapsed time inside each day's window, so a day with a DST change has a window
 *       that is one hour longer or shorter than usual, exactly as the people who work it experience it.
 *   <li>Positions are exact (seconds are kept); counted durations are floored to whole minutes.
 *   <li>A deadline that falls exactly at closing time is <em>at</em> closing time, not the next morning.
 * </ul>
 */
public final class BusinessTime {

    /** The longest span (in calendar days) any calculation walks; larger requests are programming or data errors. */
    static final int MAX_DAYS = 3650;

    private BusinessTime() {}

    /**
     * The instant by which {@code minutes} of working time have elapsed after {@code from}. A start outside working
     * time rolls forward to the next window start. {@code minutes <= 0} returns {@code from} unchanged: nothing is left
     * to wait for, so there is no reason to move the instant to the next working day.
     */
    public static Instant addMinutes(WorkSchedule schedule, Instant from, long minutes) {
        if (minutes <= 0) {
            return from;
        }
        Duration remaining = Duration.ofMinutes(minutes);
        if (schedule == null) {
            return from.plus(remaining);
        }
        LocalDate day = schedule.localDate(from);
        for (int i = 0; i < MAX_DAYS; i++, day = day.plusDays(1)) {
            if (!schedule.isWorkingDay(day)) {
                continue;
            }
            Instant windowStart = schedule.windowStart(day);
            Instant windowEnd = schedule.windowEnd(day);
            Instant begin = from.isAfter(windowStart) ? from : windowStart;
            if (!begin.isBefore(windowEnd)) {
                continue;
            }
            Duration available = Duration.between(begin, windowEnd);
            if (remaining.compareTo(available) <= 0) {
                return begin.plus(remaining);
            }
            remaining = remaining.minus(available);
        }
        throw new IllegalStateException("No working time found within " + MAX_DAYS + " days; check the calendar.");
    }

    /**
     * Whole working minutes between two instants. Negative when {@code to} is before {@code from}, so that the
     * remaining time of an overdue clock is simply {@code minutesBetween(now, due)}.
     */
    public static long minutesBetween(WorkSchedule schedule, Instant from, Instant to) {
        if (to.isBefore(from)) {
            return -minutesBetween(schedule, to, from);
        }
        if (schedule == null) {
            return Duration.between(from, to).toMinutes();
        }
        LocalDate day = schedule.localDate(from);
        LocalDate last = schedule.localDate(to);
        if (ChronoUnit.DAYS.between(day, last) > MAX_DAYS) {
            throw new IllegalArgumentException("The span is longer than " + MAX_DAYS + " days.");
        }
        Duration total = Duration.ZERO;
        for (; !day.isAfter(last); day = day.plusDays(1)) {
            if (!schedule.isWorkingDay(day)) {
                continue;
            }
            Instant start = max(schedule.windowStart(day), from);
            Instant end = min(schedule.windowEnd(day), to);
            if (start.isBefore(end)) {
                total = total.plus(Duration.between(start, end));
            }
        }
        return total.toMinutes();
    }

    /** {@code ceil(target * percent / 100)} without floating point. */
    public static long percentOf(long target, int percent) {
        return (target * percent + 99) / 100;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
