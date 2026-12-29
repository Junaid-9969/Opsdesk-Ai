package com.opsdesk.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ReportRangeTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-11-12");

    @Test
    void defaultsToThirtyDaysEndingToday() {
        ReportRange range = ReportRange.of(null, null, TODAY);
        assertEquals(LocalDate.parse("2026-10-14"), range.from());
        assertEquals(TODAY, range.to());
    }

    @Test
    void missingStartIsThirtyDaysBeforeTheGivenEnd() {
        ReportRange range = ReportRange.of(null, LocalDate.parse("2026-03-31"), TODAY);
        assertEquals(LocalDate.parse("2026-03-02"), range.from());
        assertEquals(LocalDate.parse("2026-03-31"), range.to());
    }

    @Test
    void missingEndIsToday() {
        ReportRange range = ReportRange.of(LocalDate.parse("2026-11-01"), null, TODAY);
        assertEquals(TODAY, range.to());
    }

    @Test
    void bothEndsAreInclusiveCalendarDaysInUtc() {
        ReportRange range = ReportRange.of(LocalDate.parse("2026-11-10"), LocalDate.parse("2026-11-10"), TODAY);
        assertEquals(Instant.parse("2026-11-10T00:00:00Z"), range.start());
        assertEquals(Instant.parse("2026-11-11T00:00:00Z"), range.endExclusive());
    }

    @Test
    void aSingleDayIsAllowed() {
        ReportRange.of(TODAY, TODAY, TODAY);
    }

    @Test
    void endBeforeStartIsRejected() {
        ApiException e = assertThrows(ApiException.class,
                () -> ReportRange.of(LocalDate.parse("2026-11-10"), LocalDate.parse("2026-11-09"), TODAY));
        assertEquals(ErrorCode.VALIDATION_FAILED, e.code());
    }

    @Test
    void theLongestAllowedRangeIs366Days() {
        LocalDate end = LocalDate.parse("2026-12-31");
        ReportRange.of(end.minusDays(365), end, TODAY);
        ApiException e = assertThrows(ApiException.class, () -> ReportRange.of(end.minusDays(366), end, TODAY));
        assertEquals(ErrorCode.VALIDATION_FAILED, e.code());
    }

    @Test
    void fileNameNamesTheRange() {
        assertEquals("tickets-2026-11-01_2026-11-12.csv",
                ReportRange.of(LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-12"), TODAY).fileName());
    }
}
