package com.opsdesk.sla.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.sla.dto.HolidayDto;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class CalendarValidatorTest {

    private static final List<Integer> WEEK = List.of(1, 2, 3, 4, 5);

    private static CalendarValidator.Validated ok(String zone, List<Integer> days, String start, String end,
                                                  List<HolidayDto> holidays) {
        return CalendarValidator.validate("Office hours", zone, days, start, end, holidays);
    }

    private static String failingField(String name, String zone, List<Integer> days, String start, String end,
                                       List<HolidayDto> holidays) {
        ApiException error = assertThrows(ApiException.class,
                () -> CalendarValidator.validate(name, zone, days, start, end, holidays));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals(1, error.fieldErrors().size());
        return error.fieldErrors().get(0).field();
    }

    private static HolidayDto holiday(String date, String name) {
        return new HolidayDto(LocalDate.parse(date), name);
    }

    @Test
    void aValidCalendarIsReturnedInStoredShape() {
        CalendarValidator.Validated v = CalendarValidator.validate("  Pune   office ", " Asia/Kolkata ",
                Arrays.asList(5, 1, 3, 3), "09:30", "18:00",
                List.of(holiday("2026-12-25", " Christmas "), holiday("2026-01-26", "Republic Day")));

        assertEquals("Pune office", v.name());
        assertEquals("Asia/Kolkata", v.timezone());
        assertEquals(LocalTime.of(9, 30), v.start());
        assertEquals(LocalTime.of(18, 0), v.end());
        assertEquals(List.of(1, 3, 5), v.workDays());
        assertEquals(List.of(holiday("2026-01-26", "Republic Day"), holiday("2026-12-25", "Christmas")), v.holidays());
    }

    @Test
    void theNameMustBeBetweenTwoAndEightyCharacters() {
        assertEquals("name", failingField(null, "UTC", WEEK, "09:00", "17:00", List.of()));
        assertEquals("name", failingField("a", "UTC", WEEK, "09:00", "17:00", List.of()));
        assertEquals("name", failingField("a".repeat(81), "UTC", WEEK, "09:00", "17:00", List.of()));
        assertDoesNotThrow(() -> CalendarValidator.validate("a".repeat(80), "UTC", WEEK, "09:00", "17:00", List.of()));
    }

    @Test
    void onlyRegionTimeZonesAreAccepted() {
        assertDoesNotThrow(() -> ok("UTC", WEEK, "09:00", "17:00", List.of()));
        assertDoesNotThrow(() -> ok("Europe/Berlin", WEEK, "09:00", "17:00", List.of()));
        assertDoesNotThrow(() -> ok("America/New_York", WEEK, "09:00", "17:00", List.of()));
        assertEquals("timezone", failingField("Office", null, WEEK, "09:00", "17:00", List.of()));
        assertEquals("timezone", failingField("Office", "", WEEK, "09:00", "17:00", List.of()));
        assertEquals("timezone", failingField("Office", "+02:00", WEEK, "09:00", "17:00", List.of()));
        assertEquals("timezone", failingField("Office", "Mars/Olympus_Mons", WEEK, "09:00", "17:00", List.of()));
        assertEquals("timezone", failingField("Office", "europe/berlin", WEEK, "09:00", "17:00", List.of()));
    }

    @Test
    void timesUseTheStrict24HourFormat() {
        for (String bad : new String[] {"9:00", "24:00", "09:60", "09:00:00", "0900", "", "  ", "ab:cd", "09.00"}) {
            assertEquals("startTime", failingField("Office", "UTC", WEEK, bad, "17:00", List.of()), bad);
            assertEquals("endTime", failingField("Office", "UTC", WEEK, "08:00", bad, List.of()), bad);
        }
        assertEquals("startTime", failingField("Office", "UTC", WEEK, null, "17:00", List.of()));
        assertEquals("endTime", failingField("Office", "UTC", WEEK, "08:00", null, List.of()));
    }

    @Test
    void theWorkingDayMustNotBeEmptyOrCrossMidnight() {
        assertEquals("endTime", failingField("Office", "UTC", WEEK, "09:00", "09:00", List.of()));
        assertEquals("endTime", failingField("Office", "UTC", WEEK, "17:00", "09:00", List.of()));
        assertEquals("endTime", failingField("Office", "UTC", WEEK, "22:00", "02:00", List.of()));
        CalendarValidator.Validated wholeDay = ok("UTC", WEEK, "00:00", "23:59", List.of());
        assertEquals(LocalTime.of(23, 59), wholeDay.end());
    }

    @Test
    void workDaysAreIsoWeekdaysAndNotEmpty() {
        assertEquals("workDays", failingField("Office", "UTC", null, "09:00", "17:00", List.of()));
        assertEquals("workDays", failingField("Office", "UTC", List.of(), "09:00", "17:00", List.of()));
        assertEquals("workDays", failingField("Office", "UTC", List.of(0), "09:00", "17:00", List.of()));
        assertEquals("workDays", failingField("Office", "UTC", List.of(1, 8), "09:00", "17:00", List.of()));
        assertEquals("workDays", failingField("Office", "UTC", Arrays.asList(1, null), "09:00", "17:00", List.of()));
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7), ok("UTC", List.of(7, 6, 5, 4, 3, 2, 1), "09:00", "17:00", List.of()).workDays());
    }

    @Test
    void holidaysAreOptionalSortedAndUnique() {
        assertEquals(List.of(), ok("UTC", WEEK, "09:00", "17:00", null).holidays());
        assertEquals(List.of(), ok("UTC", WEEK, "09:00", "17:00", List.of()).holidays());
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(holiday("2026-12-25", "Christmas"), holiday("2026-12-25", "Boxing day"))));
    }

    @Test
    void everyHolidayNeedsADateInASaneRangeAndAName() {
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(new HolidayDto(null, "No date"))));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                Arrays.asList(holiday("2026-12-25", "Christmas"), null)));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(holiday("1999-12-31", "Too early"))));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(holiday("2101-01-01", "Too late"))));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(holiday("2026-12-25", "   "))));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(holiday("2026-12-25", null))));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00",
                List.of(holiday("2026-12-25", "x".repeat(101)))));
        assertDoesNotThrow(() -> ok("UTC", WEEK, "09:00", "17:00",
                List.of(holiday("2000-01-01", "x".repeat(100)), holiday("2100-12-31", "Last day"))));
    }

    @Test
    void aCalendarHasAtMostThreeHundredSixtySixHolidays() {
        LocalDate first = LocalDate.of(2026, 1, 1);
        List<HolidayDto> max = new ArrayList<>();
        for (int i = 0; i < CalendarValidator.MAX_HOLIDAYS; i++) {
            max.add(new HolidayDto(first.plusDays(i), "Day " + i));
        }
        assertEquals(CalendarValidator.MAX_HOLIDAYS, ok("UTC", WEEK, "09:00", "17:00", max).holidays().size());

        max.add(new HolidayDto(first.plusDays(CalendarValidator.MAX_HOLIDAYS), "One too many"));
        assertEquals("holidays", failingField("Office", "UTC", WEEK, "09:00", "17:00", max));
        assertTrue(max.size() > CalendarValidator.MAX_HOLIDAYS);
    }
}
