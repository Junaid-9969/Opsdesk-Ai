package com.opsdesk.sla.calc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BusinessTimeTest {

    static final ZoneId UTC = ZoneId.of("UTC");
    static final Set<DayOfWeek> WEEKDAYS = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);

    /** Monday-Friday 09:00-17:00 UTC. 2026-03-02 is a Monday. */
    static final WorkSchedule STD = new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS, Set.of());

    static Instant at(String localDateTime, ZoneId zone) {
        return LocalDateTime.parse(localDateTime).atZone(zone).toInstant();
    }

    static Instant utc(String localDateTime) {
        return at(localDateTime, UTC);
    }

    // ---- addMinutes: the ordinary cases -------------------------------------------------------

    @Test
    void addsWithinTheSameDay() {
        assertEquals(utc("2026-03-02T10:30"), BusinessTime.addMinutes(STD, utc("2026-03-02T10:00"), 30));
    }

    @Test
    void aDeadlineExactlyAtClosingTimeIsAtClosingTimeNotNextMorning() {
        assertEquals(utc("2026-03-02T17:00"), BusinessTime.addMinutes(STD, utc("2026-03-02T16:30"), 30));
        assertEquals(utc("2026-03-02T17:00"), BusinessTime.addMinutes(STD, utc("2026-03-02T09:00"), 480));
    }

    @Test
    void continuesTheNextWorkingDayAfterClosing() {
        assertEquals(utc("2026-03-03T09:30"), BusinessTime.addMinutes(STD, utc("2026-03-02T16:30"), 60));
        assertEquals(utc("2026-03-03T09:01"), BusinessTime.addMinutes(STD, utc("2026-03-02T09:00"), 481));
    }

    @Test
    void aStartBeforeOpeningRollsForwardToOpening() {
        assertEquals(utc("2026-03-02T09:30"), BusinessTime.addMinutes(STD, utc("2026-03-02T07:00"), 30));
    }

    @Test
    void aStartAfterClosingRollsForwardToTheNextOpening() {
        assertEquals(utc("2026-03-03T09:30"), BusinessTime.addMinutes(STD, utc("2026-03-02T18:00"), 30));
        assertEquals(utc("2026-03-03T09:01"), BusinessTime.addMinutes(STD, utc("2026-03-02T17:00"), 1));
    }

    @Test
    void fridayEveningWaitsForMondayMorning() {
        // 2026-03-06 is a Friday: a 9-minute target started at 17:30 ends Monday 09:09
        assertEquals(utc("2026-03-09T09:09"), BusinessTime.addMinutes(STD, utc("2026-03-06T17:30"), 9));
        assertEquals(utc("2026-03-09T09:15"), BusinessTime.addMinutes(STD, utc("2026-03-07T12:00"), 15)); // Saturday
        assertEquals(utc("2026-03-09T09:15"), BusinessTime.addMinutes(STD, utc("2026-03-08T12:00"), 15)); // Sunday
    }

    @Test
    void fiveFullBusinessDaysEndFridayAtClosing() {
        assertEquals(utc("2026-03-06T17:00"), BusinessTime.addMinutes(STD, utc("2026-03-02T09:00"), 2400));
        assertEquals(utc("2026-03-09T09:01"), BusinessTime.addMinutes(STD, utc("2026-03-02T09:00"), 2401));
    }

    @Test
    void tenBusinessDaysSpanTwoWeeks() {
        assertEquals(utc("2026-03-13T17:00"), BusinessTime.addMinutes(STD, utc("2026-03-02T09:00"), 4800));
    }

    @Test
    void nothingToWaitForLeavesTheInstantUntouchedEvenOutsideWorkingTime() {
        Instant saturday = utc("2026-03-07T12:00");
        assertEquals(saturday, BusinessTime.addMinutes(STD, saturday, 0));
        assertEquals(saturday, BusinessTime.addMinutes(STD, saturday, -5));
    }

    @Test
    void secondsAreKept() {
        assertEquals(utc("2026-03-02T10:30:30"), BusinessTime.addMinutes(STD, utc("2026-03-02T10:00:30"), 30));
    }

    @Test
    void aCalendarWithOneWorkingDayWaitsForThatDay() {
        WorkSchedule wednesdays = new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0),
                EnumSet.of(DayOfWeek.WEDNESDAY), Set.of());
        assertEquals(utc("2026-03-04T09:30"), BusinessTime.addMinutes(wednesdays, utc("2026-03-02T10:00"), 30));
        assertEquals(utc("2026-03-11T09:10"), BusinessTime.addMinutes(wednesdays, utc("2026-03-04T16:50"), 20));
    }

    // ---- holidays -----------------------------------------------------------------------------

    @Test
    void aHolidayIsSkipped() {
        WorkSchedule mondayOff = new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS,
                Set.of(LocalDate.of(2026, 3, 9)));
        // Friday 16:30 + 60: 30 minutes on Friday, the rest on Tuesday because Monday is a holiday
        assertEquals(utc("2026-03-10T09:30"), BusinessTime.addMinutes(mondayOff, utc("2026-03-06T16:30"), 60));
        // a start on the holiday itself rolls to the next working day
        assertEquals(utc("2026-03-10T09:09"), BusinessTime.addMinutes(mondayOff, utc("2026-03-09T10:00"), 9));
        assertEquals(utc("2026-03-10T09:09"), BusinessTime.addMinutes(mondayOff, utc("2026-03-06T17:30"), 9));
    }

    @Test
    void consecutiveHolidaysAreAllSkipped() {
        WorkSchedule off = new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS,
                Set.of(LocalDate.of(2026, 3, 9), LocalDate.of(2026, 3, 10)));
        assertEquals(utc("2026-03-11T09:09"), BusinessTime.addMinutes(off, utc("2026-03-06T17:30"), 9));
    }

    // ---- 24x7 ---------------------------------------------------------------------------------

    @Test
    void withoutACalendarMinutesAreWallClockMinutes() {
        assertEquals(utc("2026-03-06T17:39"), BusinessTime.addMinutes(null, utc("2026-03-06T17:30"), 9));
        assertEquals(utc("2026-03-08T17:30"), BusinessTime.addMinutes(null, utc("2026-03-06T17:30"), 2880));
        assertEquals(3960, BusinessTime.minutesBetween(null, utc("2026-03-06T16:00"), utc("2026-03-09T10:00")));
    }

    // ---- time zones and DST -------------------------------------------------------------------

    @Test
    void anOffsetChangeBetweenFridayAndMondayIsRespected() {
        // New York switches to summer time on Sunday 2026-03-08: Friday is UTC-5, Monday UTC-4
        ZoneId ny = ZoneId.of("America/New_York");
        WorkSchedule schedule = new WorkSchedule(ny, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS, Set.of());
        assertEquals(at("2026-03-09T10:00", ny), BusinessTime.addMinutes(schedule, at("2026-03-06T16:00", ny), 120));
        assertEquals(120, BusinessTime.minutesBetween(schedule, at("2026-03-06T16:00", ny), at("2026-03-09T10:00", ny)));
    }

    @Test
    void aWindowThatContainsTheMissingHourOfSpringForwardIsOneHourShorter() {
        // Berlin 2026-03-29: 02:00 -> 03:00. A seven-day window 01:00-05:00 has only 3 real hours that day.
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        WorkSchedule nights = new WorkSchedule(berlin, LocalTime.of(1, 0), LocalTime.of(5, 0),
                EnumSet.allOf(DayOfWeek.class), Set.of());
        assertEquals(180, BusinessTime.minutesBetween(nights, at("2026-03-29T01:00", berlin), at("2026-03-29T05:00", berlin)));
        assertEquals(240, BusinessTime.minutesBetween(nights, at("2026-03-28T01:00", berlin), at("2026-03-28T05:00", berlin)));
        // 240 minutes from 01:00 on the short day: 180 that day, 60 on the next
        assertEquals(at("2026-03-30T02:00", berlin), BusinessTime.addMinutes(nights, at("2026-03-29T01:00", berlin), 240));
    }

    @Test
    void aWindowThatContainsTheRepeatedHourOfFallBackIsOneHourLonger() {
        // Berlin 2026-10-25: 03:00 -> 02:00, so 01:00-05:00 has 5 real hours
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        WorkSchedule nights = new WorkSchedule(berlin, LocalTime.of(1, 0), LocalTime.of(5, 0),
                EnumSet.allOf(DayOfWeek.class), Set.of());
        assertEquals(300, BusinessTime.minutesBetween(nights, at("2026-10-25T01:00", berlin), at("2026-10-25T05:00", berlin)));
        assertEquals(at("2026-10-25T05:00", berlin), BusinessTime.addMinutes(nights, at("2026-10-25T01:00", berlin), 300));
    }

    @Test
    void europeanWeekdaysAroundTheClockChangeKeepTheirLocalOpeningHours() {
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        WorkSchedule schedule = new WorkSchedule(berlin, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS, Set.of());
        // Friday 2026-03-27 16:00 (UTC+1) + 120 -> Monday 2026-03-30 10:00 (UTC+2)
        assertEquals(at("2026-03-30T10:00", berlin), BusinessTime.addMinutes(schedule, at("2026-03-27T16:00", berlin), 120));
    }

    @Test
    void aHalfHourOffsetZoneWorks() {
        ZoneId kolkata = ZoneId.of("Asia/Kolkata");
        WorkSchedule schedule = new WorkSchedule(kolkata, LocalTime.of(9, 30), LocalTime.of(18, 30), WEEKDAYS, Set.of());
        assertEquals(at("2026-03-09T10:00", kolkata), BusinessTime.addMinutes(schedule, at("2026-03-06T18:00", kolkata), 60));
        assertEquals(60, BusinessTime.minutesBetween(schedule, at("2026-03-06T18:00", kolkata), at("2026-03-09T10:00", kolkata)));
        // 09:30 IST is 04:00 UTC
        assertEquals(Instant.parse("2026-03-02T04:00:00Z"), schedule.windowStart(LocalDate.of(2026, 3, 2)));
    }

    // ---- minutesBetween -----------------------------------------------------------------------

    @Test
    void countsOnlyWorkingMinutes() {
        assertEquals(60, BusinessTime.minutesBetween(STD, utc("2026-03-02T09:00"), utc("2026-03-02T10:00")));
        assertEquals(120, BusinessTime.minutesBetween(STD, utc("2026-03-06T16:00"), utc("2026-03-09T10:00")));
        assertEquals(0, BusinessTime.minutesBetween(STD, utc("2026-03-07T00:00"), utc("2026-03-08T23:59")));
        assertEquals(0, BusinessTime.minutesBetween(STD, utc("2026-03-02T17:00"), utc("2026-03-03T09:00")));
        assertEquals(2400, BusinessTime.minutesBetween(STD, utc("2026-03-02T09:00"), utc("2026-03-06T17:00")));
        assertEquals(2400, BusinessTime.minutesBetween(STD, utc("2026-03-02T00:00"), utc("2026-03-08T00:00")));
    }

    @Test
    void holidaysDoNotCount() {
        WorkSchedule mondayOff = new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS,
                Set.of(LocalDate.of(2026, 3, 9)));
        assertEquals(120, BusinessTime.minutesBetween(mondayOff, utc("2026-03-06T16:00"), utc("2026-03-10T10:00")));
    }

    @Test
    void partialMinutesAreFlooredAndTheOrderOfTheArgumentsOnlyFlipsTheSign() {
        assertEquals(0, BusinessTime.minutesBetween(STD, utc("2026-03-02T09:00:00"), utc("2026-03-02T09:00:59")));
        assertEquals(1, BusinessTime.minutesBetween(STD, utc("2026-03-02T09:00:00"), utc("2026-03-02T09:01:30")));
        Instant a = utc("2026-03-02T10:00");
        Instant b = utc("2026-03-04T15:20");
        assertEquals(-BusinessTime.minutesBetween(STD, a, b), BusinessTime.minutesBetween(STD, b, a));
        assertTrue(BusinessTime.minutesBetween(STD, a, b) > 0);
    }

    @Test
    void addingAndMeasuringAreInverseOperationsInsideWorkingTime() {
        Instant[] starts = {utc("2026-03-02T09:00"), utc("2026-03-02T13:17"), utc("2026-03-06T16:59"), utc("2026-03-04T11:30")};
        for (Instant from : starts) {
            for (long minutes : new long[] {1, 59, 60, 479, 480, 481, 1000, 2400, 5000}) {
                Instant due = BusinessTime.addMinutes(STD, from, minutes);
                assertEquals(minutes, BusinessTime.minutesBetween(STD, from, due), from + " + " + minutes);
            }
        }
    }

    @Test
    void percentOfRoundsUp() {
        assertEquals(384, BusinessTime.percentOf(480, 80));
        assertEquals(12, BusinessTime.percentOf(15, 75));
        assertEquals(1, BusinessTime.percentOf(1, 1));
        assertEquals(99, BusinessTime.percentOf(100, 99));
    }

    // ---- schedule validation ------------------------------------------------------------------

    @Test
    void aScheduleNeedsAWindowThatDoesNotCrossMidnightAndAtLeastOneWorkingDay() {
        assertThrows(IllegalArgumentException.class, () ->
                new WorkSchedule(UTC, LocalTime.of(17, 0), LocalTime.of(9, 0), WEEKDAYS, Set.of()));
        assertThrows(IllegalArgumentException.class, () ->
                new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(9, 0), WEEKDAYS, Set.of()));
        assertThrows(IllegalArgumentException.class, () ->
                new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0), Set.of(), Set.of()));
    }

    @Test
    void aCalendarWhoseHolidaysSwallowTheWholeHorizonFailsLoudlyInsteadOfLooping() {
        Set<LocalDate> everyDay = new java.util.HashSet<>();
        LocalDate day = LocalDate.of(2026, 3, 1);
        for (int i = 0; i < 4000; i++) {
            everyDay.add(day.plusDays(i));
        }
        WorkSchedule closed = new WorkSchedule(UTC, LocalTime.of(9, 0), LocalTime.of(17, 0), WEEKDAYS, everyDay);
        assertThrows(IllegalStateException.class, () -> BusinessTime.addMinutes(closed, utc("2026-03-02T10:00"), 10));
    }
}
