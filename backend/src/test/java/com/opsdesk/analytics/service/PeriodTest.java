package com.opsdesk.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PeriodTest {

    private static final Instant NOON_ON_THE_30TH = Instant.parse("2026-11-30T12:00:00Z");

    @Test
    void defaultsToThirtyDays() {
        Period period = Period.of(null, NOON_ON_THE_30TH);
        assertEquals(30, period.days());
    }

    @Test
    void startsAtMidnightUtcSoThatTodayIsTheLastDay() {
        Period period = Period.of(30, NOON_ON_THE_30TH);
        assertEquals(Instant.parse("2026-11-01T00:00:00Z"), period.start());
        assertEquals(LocalDate.parse("2026-11-01"), period.firstDay());
        assertEquals(LocalDate.parse("2026-11-30"), period.lastDay());
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), period.endExclusive());
    }

    @Test
    void listsEveryDayOldestFirstWithoutGaps() {
        Period period = Period.of(7, Instant.parse("2026-03-02T23:59:59Z"));
        List<LocalDate> dates = period.dates();
        assertEquals(7, dates.size());
        assertEquals(LocalDate.parse("2026-02-24"), dates.get(0));
        assertEquals(LocalDate.parse("2026-03-02"), dates.get(6));
        for (int i = 1; i < dates.size(); i++) {
            assertEquals(dates.get(i - 1).plusDays(1), dates.get(i));
        }
    }

    @Test
    void numberOfDatesAlwaysEqualsTheRequestedDaysAcrossMonthAndYearBoundaries() {
        for (int days : new int[] {7, 30, 31, 90}) {
            for (String today : new String[] {"2026-01-01T00:00:00Z", "2026-03-01T10:00:00Z", "2028-02-29T23:59:59Z"}) {
                assertEquals(days, Period.of(days, Instant.parse(today)).dates().size(), days + " days ending " + today);
            }
        }
    }

    @Test
    void midnightBelongsToTheNewDay() {
        Period period = Period.of(7, Instant.parse("2026-11-12T00:00:00Z"));
        assertEquals(LocalDate.parse("2026-11-12"), period.lastDay());
        assertEquals(LocalDate.parse("2026-11-06"), period.firstDay());
    }

    @Test
    void acceptsTheBoundsAndRejectsEverythingOutside() {
        assertEquals(7, Period.of(7, NOON_ON_THE_30TH).days());
        assertEquals(90, Period.of(90, NOON_ON_THE_30TH).days());
        for (int bad : new int[] {-1, 0, 1, 6, 91, 365}) {
            ApiException e = assertThrows(ApiException.class, () -> Period.of(bad, NOON_ON_THE_30TH), "days=" + bad);
            assertEquals(ErrorCode.VALIDATION_FAILED, e.code());
            assertTrue(e.fieldErrors().stream().anyMatch(f -> f.field().equals("days")));
        }
    }
}
