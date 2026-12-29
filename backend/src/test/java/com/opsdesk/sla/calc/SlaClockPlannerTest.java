package com.opsdesk.sla.calc;

import static com.opsdesk.sla.calc.BusinessTimeTest.STD;
import static com.opsdesk.sla.calc.BusinessTimeTest.utc;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.sla.api.SlaState;
import com.opsdesk.sla.calc.SlaClockPlanner.Clock;
import com.opsdesk.sla.calc.SlaClockPlanner.Notice;
import com.opsdesk.sla.calc.SlaClockPlanner.NoticeKind;
import com.opsdesk.sla.calc.SlaClockPlanner.Result;
import com.opsdesk.sla.calc.SlaClockPlanner.Terms;
import com.opsdesk.tickets.domain.TicketStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SlaClockPlannerTest {

    private static final UUID TICKET = UUID.randomUUID();
    /** 60 minutes to respond, one business day (480) to resolve, escalation at 80 %. */
    private static final Terms MEDIUM = new Terms(UUID.randomUUID(), "Incident / Medium", UUID.randomUUID(), 60, 480, 80);
    /** 30 / 240, escalation at 75 %. */
    private static final Terms HIGH = new Terms(UUID.randomUUID(), "Incident / High", null, 30, 240, 75);

    private static final Instant CREATED = utc("2026-03-02T10:00"); // a Monday

    private static SlaRow created() {
        return SlaClockPlanner.create(TICKET, MEDIUM, CREATED, STD);
    }

    private static Result status(SlaRow row, TicketStatus from, TicketStatus to, String at) {
        return SlaClockPlanner.statusChanged(row, from, to, utc(at), STD);
    }

    private static List<NoticeKind> kinds(Result result) {
        return result.notices().stream().map(Notice::kind).toList();
    }

    // ---- creation -----------------------------------------------------------------------------

    @Test
    void aNewTicketGetsBothClocksFromThePolicy() {
        SlaRow row = created();
        assertEquals(SlaState.ON_TRACK, row.frState);
        assertEquals(SlaState.ON_TRACK, row.resState);
        assertEquals("Incident / Medium", row.policyName);
        assertEquals(MEDIUM.calendarId(), row.calendarId);
        assertEquals(80, row.thresholdPercent);
        assertEquals(utc("2026-03-02T11:00"), row.frDueAt);
        assertEquals(utc("2026-03-02T10:48"), row.frWarnAt);   // ceil(60 * 80 / 100) = 48
        assertEquals(utc("2026-03-03T10:00"), row.resDueAt);   // 420 minutes today, 60 tomorrow
        assertEquals(utc("2026-03-02T16:24"), row.resWarnAt);  // 384 business minutes after 10:00
        assertEquals(0, row.resConsumedMinutes);
        assertEquals(CREATED, row.resSegmentStartedAt);
        assertTrue(row.hasSla());
    }

    @Test
    void withoutAMatchingPolicyThereAreNoClocks() {
        SlaRow row = SlaClockPlanner.create(TICKET, null, CREATED, STD);
        assertEquals(SlaState.NONE, row.frState);
        assertEquals(SlaState.NONE, row.resState);
        assertFalse(row.hasSla());
        assertNull(row.frDueAt);
        // and nothing ever starts later
        Result changed = status(row, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T12:00");
        assertEquals(SlaState.NONE, changed.row().resState);
        assertTrue(changed.notices().isEmpty());
    }

    @Test
    void aTicketCreatedOutsideWorkingHoursStartsCountingWhenWorkResumes() {
        SlaRow row = SlaClockPlanner.create(TICKET, MEDIUM, utc("2026-03-07T12:00"), STD); // Saturday
        assertEquals(utc("2026-03-09T10:00"), row.frDueAt);
        assertEquals(utc("2026-03-09T17:00"), row.resDueAt);
    }

    @Test
    void theClockSnapshotsThePolicyNotItsLaterEdits() {
        SlaRow row = created();
        // the row carries everything it needs: name, calendar, threshold and targets
        assertEquals(60, row.frTargetMinutes);
        assertEquals(480, row.resTargetMinutes);
    }

    // ---- first response -----------------------------------------------------------------------

    @Test
    void aResponseBeforeTheDeadlineMeetsTheTarget() {
        Result result = SlaClockPlanner.firstStaffResponse(created(), utc("2026-03-02T10:30"));
        assertEquals(SlaState.MET, result.row().frState);
        assertEquals(utc("2026-03-02T10:30"), result.row().frMetAt);
        assertTrue(result.notices().isEmpty());
    }

    @Test
    void aResponseExactlyAtTheDeadlineIsLate() {
        Result result = SlaClockPlanner.firstStaffResponse(created(), utc("2026-03-02T11:00"));
        assertEquals(SlaState.BREACHED, result.row().frState);
        assertEquals(utc("2026-03-02T11:00"), result.row().frBreachedAt);
    }

    @Test
    void aLateResponseIsABreachEvenWhenTheScheduledCheckNeverRan() {
        Result result = SlaClockPlanner.firstStaffResponse(created(), utc("2026-03-02T14:00"));
        assertEquals(SlaState.BREACHED, result.row().frState);
        assertEquals(utc("2026-03-02T11:00"), result.row().frBreachedAt, "the breach happened at the deadline");
        assertNull(result.row().frMetAt);
        assertEquals(List.of(NoticeKind.BREACHED), kinds(result));
        assertEquals(Clock.FIRST_RESPONSE, result.notices().get(0).clock());
    }

    @Test
    void aBreachThatWasAlreadyNoticedIsNeitherChangedNorAnnouncedTwice() {
        SlaRow row = created();
        row.frState = SlaState.BREACHED;
        row.frBreachedAt = row.frDueAt;
        Result result = SlaClockPlanner.firstStaffResponse(row, utc("2026-03-02T14:00"));
        assertEquals(SlaState.BREACHED, result.row().frState);
        assertTrue(result.notices().isEmpty());
    }

    @Test
    void anAtRiskClockCanStillBeMetAndAnAlreadyMetClockStaysMet() {
        SlaRow row = created();
        row.frState = SlaState.AT_RISK;
        row.frWarnedAt = utc("2026-03-02T10:48");
        Result met = SlaClockPlanner.firstStaffResponse(row, utc("2026-03-02T10:55"));
        assertEquals(SlaState.MET, met.row().frState);
        Result again = SlaClockPlanner.firstStaffResponse(met.row(), utc("2026-03-02T12:00"));
        assertEquals(SlaState.MET, again.row().frState);
        assertEquals(utc("2026-03-02T10:55"), again.row().frMetAt);
    }

    @Test
    void thePlannerNeverChangesItsInput() {
        SlaRow original = created();
        Result result = SlaClockPlanner.firstStaffResponse(original, utc("2026-03-02T10:30"));
        assertNotSame(original, result.row());
        assertEquals(SlaState.ON_TRACK, original.frState);
        assertNull(original.frMetAt);
    }

    // ---- pause and resume ---------------------------------------------------------------------

    @Test
    void waitingForTheRequesterPausesTheResolutionClockAndKeepsTheConsumedTime() {
        Result result = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T12:00");
        SlaRow row = result.row();
        assertEquals(SlaState.PAUSED, row.resState);
        assertEquals(120, row.resConsumedMinutes);
        assertNull(row.resSegmentStartedAt);
        assertNull(row.resDueAt);
        assertNull(row.resWarnAt);
        assertEquals(utc("2026-03-02T12:00"), row.pausedAt);
        assertEquals(List.of(NoticeKind.PAUSED), kinds(result));
        assertEquals(SlaState.ON_TRACK, row.frState, "the first-response clock never pauses");
        assertEquals(CREATED.plusSeconds(3600), row.frDueAt);
    }

    @Test
    void resumingContinuesWithTheRemainingTime() {
        SlaRow paused = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T12:00").row();
        Result result = status(paused, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-03T10:00");
        SlaRow row = result.row();
        assertEquals(SlaState.ON_TRACK, row.resState);
        assertEquals(utc("2026-03-03T16:00"), row.resDueAt);   // 360 minutes remain
        assertEquals(utc("2026-03-03T14:24"), row.resWarnAt);  // warn after 384 - 120 = 264 more minutes
        assertEquals(utc("2026-03-03T10:00"), row.resSegmentStartedAt);
        assertNull(row.pausedAt);
        assertEquals(List.of(NoticeKind.RESUMED), kinds(result));
        assertEquals(utc("2026-03-03T16:00"), result.notices().get(0).dueAt());
    }

    @Test
    void pausingTwiceAccumulatesTheConsumedTime() {
        SlaRow row = created();
        row = status(row, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T11:00").row(); // 60 consumed
        row = status(row, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-02T14:00").row();
        row = status(row, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T15:30").row(); // +90
        assertEquals(150, row.resConsumedMinutes);
        row = status(row, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-03T09:00").row();
        assertEquals(utc("2026-03-03T14:30"), row.resDueAt); // 330 minutes remain from Tuesday 09:00
    }

    @Test
    void timeSpentWaitingOutsideWorkingHoursConsumesNothing() {
        // created Friday 16:00, paused Friday 16:30, resumed Monday: only 30 minutes were consumed
        SlaRow row = SlaClockPlanner.create(TICKET, MEDIUM, utc("2026-03-06T16:00"), STD);
        row = status(row, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-06T16:30").row();
        assertEquals(30, row.resConsumedMinutes);
        row = status(row, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-09T09:00").row();
        assertEquals(utc("2026-03-09T16:30"), row.resDueAt);
    }

    @Test
    void aWarningThatAlreadyHappenedIsNotLostAcrossPauseAndResume() {
        SlaRow row = created();
        row.resState = SlaState.AT_RISK;
        row.resWarnedAt = utc("2026-03-02T16:24");
        row = status(row, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T16:40").row();
        assertEquals(SlaState.PAUSED, row.resState);
        row = status(row, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-03T09:00").row();
        assertEquals(SlaState.AT_RISK, row.resState, "no second warning, no step back to ON_TRACK");
        assertEquals(utc("2026-03-02T16:24"), row.resWarnAt);
        assertEquals(utc("2026-03-03T09:00").plusSeconds(0), row.resSegmentStartedAt);
    }

    @Test
    void aDeadlineThatPassedUnnoticedIsSettledAsABreachInsteadOfBeingPaused() {
        // due Tuesday 10:00; the scheduled check has not run; the ticket moves to "waiting" at 11:00
        Result result = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-03T11:00");
        assertEquals(SlaState.BREACHED, result.row().resState);
        assertEquals(utc("2026-03-03T10:00"), result.row().resBreachedAt);
        assertEquals(List.of(NoticeKind.BREACHED), kinds(result));
        assertEquals(Clock.RESOLUTION, result.notices().get(0).clock());
    }

    @Test
    void aBreachedClockDoesNotPauseOrResume() {
        SlaRow row = created();
        row.resState = SlaState.BREACHED;
        row.resBreachedAt = row.resDueAt;
        row = status(row, TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-03T11:00").row();
        assertEquals(SlaState.BREACHED, row.resState);
        row = status(row, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-03T12:00").row();
        assertEquals(SlaState.BREACHED, row.resState);
    }

    @Test
    void movingBetweenOrdinaryStatesChangesNothing() {
        SlaRow before = created();
        Result result = status(before, TicketStatus.NEW, TicketStatus.TRIAGED, "2026-03-02T10:05");
        assertEquals(SlaState.ON_TRACK, result.row().resState);
        assertEquals(before.resDueAt, result.row().resDueAt);
        assertTrue(result.notices().isEmpty());
    }

    // ---- resolve, close, reopen ---------------------------------------------------------------

    @Test
    void resolvingBeforeTheDeadlineMeetsTheResolutionTarget() {
        Result result = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-02T15:00");
        assertEquals(SlaState.MET, result.row().resState);
        assertEquals(utc("2026-03-02T15:00"), result.row().resMetAt);
        assertNull(result.row().resSegmentStartedAt);
        assertEquals(utc("2026-03-03T10:00"), result.row().resDueAt, "the deadline stays visible for reports");
    }

    @Test
    void resolvingAlsoStopsAFirstResponseClockThatIsStillRunning() {
        Result onTime = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-02T10:20");
        assertEquals(SlaState.MET, onTime.row().frState);
        Result late = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-02T15:00");
        assertEquals(SlaState.BREACHED, late.row().frState);
        assertEquals(List.of(NoticeKind.BREACHED), kinds(late));
        assertEquals(Clock.FIRST_RESPONSE, late.notices().get(0).clock());
    }

    @Test
    void resolvingAfterTheDeadlineIsABreachEvenIfNobodyNoticedBefore() {
        Result result = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-03T12:00");
        assertEquals(SlaState.BREACHED, result.row().resState);
        assertEquals(utc("2026-03-03T10:00"), result.row().resBreachedAt);
        assertNull(result.row().resMetAt);
        assertTrue(kinds(result).contains(NoticeKind.BREACHED));
    }

    @Test
    void resolvingWhileWaitingMeetsTheTargetBecausePausedTimeDoesNotCount() {
        SlaRow paused = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T12:00").row();
        Result result = status(paused, TicketStatus.WAITING_FOR_USER, TicketStatus.RESOLVED, "2026-03-20T09:00");
        assertEquals(SlaState.MET, result.row().resState);
        assertNull(result.row().pausedAt);
    }

    @Test
    void anAlreadyBreachedClockStaysBreachedWhenResolvedAndIsNotAnnouncedAgain() {
        SlaRow row = created();
        row.resState = SlaState.BREACHED;
        row.resBreachedAt = row.resDueAt;
        Result result = status(row, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-04T09:00");
        assertEquals(SlaState.BREACHED, result.row().resState);
        assertFalse(result.notices().stream().anyMatch(n -> n.clock() == Clock.RESOLUTION));
    }

    @Test
    void closingAResolvedTicketChangesNothing() {
        SlaRow resolved = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-02T15:00").row();
        Result closed = status(resolved, TicketStatus.RESOLVED, TicketStatus.CLOSED, "2026-03-09T15:00");
        assertEquals(SlaState.MET, closed.row().resState);
        assertEquals(utc("2026-03-02T15:00"), closed.row().resMetAt);
    }

    @Test
    void reopeningStartsANewCycleFromScratch() {
        SlaRow resolved = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-02T15:00").row();
        resolved.resWarnedAt = utc("2026-03-02T14:00");
        Result reopened = status(resolved, TicketStatus.RESOLVED, TicketStatus.REOPENED, "2026-03-04T11:00"); // a Wednesday
        SlaRow row = reopened.row();
        assertEquals(SlaState.ON_TRACK, row.resState);
        assertEquals(0, row.resConsumedMinutes);
        assertEquals(utc("2026-03-04T11:00"), row.resSegmentStartedAt);
        assertEquals(utc("2026-03-05T11:00"), row.resDueAt);   // a full 480 business minutes again: 360 Wednesday + 120 Thursday
        assertEquals(utc("2026-03-04T11:00").plusSeconds(0), row.resSegmentStartedAt);
        assertNull(row.resMetAt);
        assertNull(row.resBreachedAt);
        assertNull(row.resWarnedAt);
        assertEquals(SlaState.BREACHED, row.frState, "the first-response clock (answered late by the resolution) is not part of a reopen");
    }

    @Test
    void aBreachedTicketThatIsReopenedGetsAFreshClock() {
        SlaRow breached = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-05T12:00").row();
        assertEquals(SlaState.BREACHED, breached.resState);
        SlaRow row = status(breached, TicketStatus.RESOLVED, TicketStatus.REOPENED, "2026-03-06T09:00").row();
        assertEquals(SlaState.ON_TRACK, row.resState);
        assertNull(row.resBreachedAt);
        assertEquals(utc("2026-03-06T17:00"), row.resDueAt);
    }

    // ---- priority change ----------------------------------------------------------------------

    @Test
    void raisingThePriorityShortensTheRunningResolutionClock() {
        SlaRow row = created();
        // two hours in, HIGH applies: target 240, consumed 120 -> 120 minutes left from now
        Result result = SlaClockPlanner.reprioritised(row, HIGH, CREATED, utc("2026-03-02T12:00"), STD, STD);
        SlaRow changed = result.row();
        assertEquals("Incident / High", changed.policyName);
        assertEquals(75, changed.thresholdPercent);
        assertEquals(240, changed.resTargetMinutes);
        assertEquals(120, changed.resConsumedMinutes);
        assertEquals(utc("2026-03-02T12:00"), changed.resSegmentStartedAt);
        assertEquals(utc("2026-03-02T14:00"), changed.resDueAt);
        assertEquals(utc("2026-03-02T13:00"), changed.resWarnAt); // ceil(240*75/100)=180 - 120 = 60 more minutes
        assertEquals(SlaState.ON_TRACK, changed.resState);
    }

    @Test
    void aMuchShorterTargetThatIsAlreadyOverdueIsSettledImmediately() {
        // 45 minutes in: the old first-response deadline (11:00) is still ahead, the new one (10:30) is already behind us
        Result result = SlaClockPlanner.reprioritised(created(), HIGH, CREATED, utc("2026-03-02T10:45"), STD, STD);
        assertEquals(SlaState.BREACHED, result.row().frState);
        assertEquals(utc("2026-03-02T10:30"), result.row().frBreachedAt);
        assertEquals(List.of(NoticeKind.BREACHED), kinds(result));
        assertEquals(Clock.FIRST_RESPONSE, result.notices().get(0).clock());
        assertEquals(SlaState.ON_TRACK, result.row().resState, "the resolution clock still has time");
    }

    @Test
    void aBreachThatAlreadyHappenedUnderTheOldPolicyKeepsItsOriginalTime() {
        // two hours in: the old deadline (11:00) passed an hour ago, so the breach is that old
        Result result = SlaClockPlanner.reprioritised(created(), HIGH, CREATED, utc("2026-03-02T12:00"), STD, STD);
        assertEquals(SlaState.BREACHED, result.row().frState);
        assertEquals(utc("2026-03-02T11:00"), result.row().frBreachedAt);
        assertEquals(List.of(NoticeKind.BREACHED), kinds(result));
    }

    @Test
    void lowerPriorityStretchesTheRunningClocks() {
        SlaRow high = SlaClockPlanner.create(TICKET, HIGH, CREATED, STD);
        Terms relaxed = new Terms(UUID.randomUUID(), "Incident / Low", null, 240, 1920, 80);
        // 20 minutes in: nothing is overdue yet under either policy
        Result result = SlaClockPlanner.reprioritised(high, relaxed, CREATED, utc("2026-03-02T10:20"), STD, STD);
        SlaRow row = result.row();
        assertTrue(result.notices().isEmpty());
        assertEquals(1920, row.resTargetMinutes);
        assertEquals(20, row.resConsumedMinutes);
        assertEquals(utc("2026-03-06T10:00"), row.resDueAt);   // 1900 business minutes from Monday 10:20
        assertEquals(utc("2026-03-05T11:36"), row.resWarnAt);  // ceil(1920 * 80 / 100) = 1536; 1516 more minutes
        assertEquals(utc("2026-03-02T14:00"), row.frDueAt);    // creation + 240 business minutes
        assertEquals(SlaState.ON_TRACK, row.frState);
        assertEquals(SlaState.ON_TRACK, row.resState);
    }

    @Test
    void finishedClocksAndEarlierBreachesAreLeftAlone() {
        SlaRow met = status(SlaClockPlanner.firstStaffResponse(created(), utc("2026-03-02T10:20")).row(),
                TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, "2026-03-02T15:00").row();
        SlaRow row = SlaClockPlanner.reprioritised(met, HIGH, CREATED, utc("2026-03-02T16:00"), STD, STD).row();
        assertEquals(SlaState.MET, row.resState);
        assertEquals(SlaState.MET, row.frState);
        assertEquals(480, row.resTargetMinutes, "a finished clock keeps the target it was measured against");
        assertEquals(60, row.frTargetMinutes);
        assertEquals("Incident / High", row.policyName);

        SlaRow breached = created();
        breached.resState = SlaState.BREACHED;
        breached.resBreachedAt = utc("2026-03-02T16:00");
        SlaRow stays = SlaClockPlanner.reprioritised(breached, HIGH, CREATED, utc("2026-03-02T17:00"), STD, STD).row();
        assertEquals(SlaState.BREACHED, stays.resState);
        assertEquals(utc("2026-03-02T16:00"), stays.resBreachedAt);
    }

    @Test
    void aPausedClockOnlyReceivesTheNewTargetAndKeepsItsConsumedTime() {
        SlaRow paused = status(created(), TicketStatus.IN_PROGRESS, TicketStatus.WAITING_FOR_USER, "2026-03-02T12:00").row();
        SlaRow row = SlaClockPlanner.reprioritised(paused, HIGH, CREATED, utc("2026-03-02T13:00"), STD, STD).row();
        assertEquals(SlaState.PAUSED, row.resState);
        assertEquals(240, row.resTargetMinutes);
        assertEquals(120, row.resConsumedMinutes);
        assertNull(row.resDueAt);
        SlaRow resumed = status(row, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, "2026-03-03T09:00").row();
        assertEquals(utc("2026-03-03T11:00"), resumed.resDueAt); // 120 minutes left
    }

    @Test
    void withoutANewPolicyOrWithoutAnSlaTheRowIsUnchanged() {
        SlaRow row = created();
        SlaRow same = SlaClockPlanner.reprioritised(row, null, CREATED, utc("2026-03-02T12:00"), STD, STD).row();
        assertEquals(row.resDueAt, same.resDueAt);
        assertEquals("Incident / Medium", same.policyName);
        SlaRow none = SlaClockPlanner.create(TICKET, null, CREATED, STD);
        SlaRow stillNone = SlaClockPlanner.reprioritised(none, HIGH, CREATED, utc("2026-03-02T12:00"), STD, STD).row();
        assertEquals(SlaState.NONE, stillNone.resState);
        assertNotNull(stillNone);
    }

    @Test
    void aChangeOfCalendarCountsThePastWithTheOldCalendarAndTheFutureWithTheNewOne() {
        // 24x7 policy first: 3 wall-clock hours consumed; then a business-hours policy
        Terms twentyFourSeven = new Terms(UUID.randomUUID(), "Critical 24x7", null, 15, 240, 75);
        SlaRow row = SlaClockPlanner.create(TICKET, twentyFourSeven, utc("2026-03-06T15:00"), null);
        Terms business = new Terms(UUID.randomUUID(), "High", UUID.randomUUID(), 30, 480, 80);
        SlaRow changed = SlaClockPlanner.reprioritised(row, business, utc("2026-03-06T15:00"), utc("2026-03-06T16:30"), null, STD).row();
        assertEquals(90, changed.resConsumedMinutes);
        // 480 - 90 = 390 business minutes from Friday 16:30: 30 that day, 360 on Monday => Monday 15:00
        assertEquals(utc("2026-03-09T15:00"), changed.resDueAt);
        assertEquals(business.calendarId(), changed.calendarId);
    }
}
