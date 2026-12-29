package com.opsdesk.sla.calc;

import static com.opsdesk.sla.calc.BusinessTimeTest.STD;
import static com.opsdesk.sla.calc.BusinessTimeTest.utc;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.sla.api.SlaState;
import com.opsdesk.sla.api.SlaSummaryDto;
import com.opsdesk.sla.calc.SlaClockPlanner.Terms;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SlaStateEvaluatorTest {

    private static final Terms MEDIUM = new Terms(UUID.randomUUID(), "Incident / Medium", UUID.randomUUID(), 60, 480, 80);
    private static final Instant CREATED = utc("2026-03-02T10:00");

    private static SlaRow row() {
        return SlaClockPlanner.create(UUID.randomUUID(), MEDIUM, CREATED, STD);
    }

    private static SlaSummaryDto summary(SlaRow row, String now, boolean responded, boolean resolved) {
        return SlaStateEvaluator.summarize(row, utc(now), STD, responded, resolved).orElseThrow();
    }

    @Test
    void aTicketWithoutAPolicyHasNoSummary() {
        SlaRow none = SlaClockPlanner.create(UUID.randomUUID(), null, CREATED, STD);
        assertTrue(SlaStateEvaluator.summarize(none, CREATED, STD, false, false).isEmpty());
    }

    @Test
    void aRunningClockShowsTheBusinessMinutesLeft() {
        SlaSummaryDto s = summary(row(), "2026-03-02T10:20", false, false);
        assertEquals(SlaState.ON_TRACK, s.firstResponse().state());
        assertEquals(40L, s.firstResponse().remainingMinutes());
        assertEquals(SlaState.ON_TRACK, s.resolution().state());
        assertEquals(460L, s.resolution().remainingMinutes()); // 400 today + 60 tomorrow
        assertEquals(SlaState.ON_TRACK, s.state());
        assertFalse(s.paused());
        assertEquals("Incident / Medium", s.policyName());
    }

    @Test
    void thresholdsAreEvaluatedAsOfNowEvenWhenTheStoredStateIsOld() {
        SlaRow row = row(); // stored ON_TRACK, warn at 10:48
        assertEquals(SlaState.AT_RISK, summary(row, "2026-03-02T10:50", false, false).firstResponse().state());
        SlaSummaryDto late = summary(row, "2026-03-02T11:30", false, false);
        assertEquals(SlaState.BREACHED, late.firstResponse().state());
        assertEquals(utc("2026-03-02T11:00"), late.firstResponse().breachedAt());
        assertEquals(-30L, late.firstResponse().remainingMinutes());
        assertEquals(SlaState.BREACHED, late.state());
    }

    @Test
    void theWorstClockDecidesTheStateOfTheTicket() {
        SlaRow row = row();
        row.frState = SlaState.MET;
        row.frMetAt = utc("2026-03-02T10:10");
        assertEquals(SlaState.ON_TRACK, summary(row, "2026-03-02T10:30", true, false).state());
        assertEquals(SlaState.AT_RISK, summary(row, "2026-03-02T16:30", true, false).state());
        assertEquals(SlaState.BREACHED, summary(row, "2026-03-03T10:30", true, false).state());
    }

    @Test
    void aMetClockReportsWhenItWasMetAndNoRemainingTime() {
        SlaRow row = row();
        row.frState = SlaState.MET;
        row.frMetAt = utc("2026-03-02T10:10");
        SlaSummaryDto s = summary(row, "2026-03-02T10:30", true, false);
        assertEquals(utc("2026-03-02T10:10"), s.firstResponse().metAt());
        assertNull(s.firstResponse().remainingMinutes());
    }

    @Test
    void aPausedClockHasNoDeadline() {
        SlaRow row = SlaClockPlanner.statusChanged(row(), com.opsdesk.tickets.domain.TicketStatus.IN_PROGRESS,
                com.opsdesk.tickets.domain.TicketStatus.WAITING_FOR_USER, utc("2026-03-02T12:00"), STD).row();
        SlaSummaryDto s = summary(row, "2026-03-05T12:00", true, false);
        assertTrue(s.paused());
        assertEquals(SlaState.PAUSED, s.resolution().state());
        assertNull(s.resolution().dueAt());
        assertNull(s.resolution().remainingMinutes());
    }

    @Test
    void aFinishedBreachedClockShowsNoRunningCountdown() {
        SlaRow row = row();
        row.frState = SlaState.BREACHED;
        row.frBreachedAt = row.frDueAt;
        assertNull(summary(row, "2026-03-02T15:00", true, false).firstResponse().remainingMinutes());
        assertEquals(-240L, summary(row, "2026-03-02T15:00", false, false).firstResponse().remainingMinutes());
    }

    @Test
    void anOverdueClockThatIsOnlyOverdueOutsideWorkingHoursStillReadsAsOverdue() {
        SlaRow row = row();
        row.resDueAt = utc("2026-03-06T17:00"); // Friday closing time
        SlaSummaryDto s = summary(row, "2026-03-07T12:00", false, false);
        assertEquals(SlaState.BREACHED, s.resolution().state());
        assertEquals(-1L, s.resolution().remainingMinutes());
    }

    @Test
    void worstStateOrdering() {
        assertEquals(SlaState.BREACHED, SlaStateEvaluator.worst(SlaState.MET, SlaState.BREACHED));
        assertEquals(SlaState.AT_RISK, SlaStateEvaluator.worst(SlaState.AT_RISK, SlaState.PAUSED));
        assertEquals(SlaState.PAUSED, SlaStateEvaluator.worst(SlaState.ON_TRACK, SlaState.PAUSED));
        assertEquals(SlaState.ON_TRACK, SlaStateEvaluator.worst(SlaState.MET, SlaState.ON_TRACK));
        assertEquals(SlaState.MET, SlaStateEvaluator.worst(SlaState.NONE, SlaState.MET));
        assertEquals(SlaState.NONE, SlaStateEvaluator.worst(SlaState.NONE, SlaState.NONE));
    }
}
