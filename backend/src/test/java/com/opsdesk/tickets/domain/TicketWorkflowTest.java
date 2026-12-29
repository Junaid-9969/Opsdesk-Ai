package com.opsdesk.tickets.domain;

import static com.opsdesk.tickets.domain.TicketStatus.CLOSED;
import static com.opsdesk.tickets.domain.TicketStatus.IN_PROGRESS;
import static com.opsdesk.tickets.domain.TicketStatus.NEW;
import static com.opsdesk.tickets.domain.TicketStatus.REOPENED;
import static com.opsdesk.tickets.domain.TicketStatus.RESOLVED;
import static com.opsdesk.tickets.domain.TicketStatus.TRIAGED;
import static com.opsdesk.tickets.domain.TicketStatus.WAITING_FOR_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.tickets.domain.TicketWorkflow.Option;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TicketWorkflowTest {

    private static Set<TicketStatus> targets(TicketStatus from, boolean staff, boolean requester, boolean window) {
        return TicketWorkflow.optionsFor(from, staff, requester, window).stream()
                .map(Option::to)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(TicketStatus.class)));
    }

    // ---- the documented edges ---------------------------------------------------------------

    @Test
    void staffMayFollowTheDocumentedHappyPath() {
        assertEquals(EnumSet.of(TRIAGED), targets(NEW, true, false, true));
        assertEquals(EnumSet.of(IN_PROGRESS, WAITING_FOR_USER), targets(TRIAGED, true, false, true));
        assertEquals(EnumSet.of(WAITING_FOR_USER, RESOLVED), targets(IN_PROGRESS, true, false, true));
        assertEquals(EnumSet.of(IN_PROGRESS, RESOLVED), targets(WAITING_FOR_USER, true, false, true));
        assertEquals(EnumSet.of(CLOSED, REOPENED), targets(RESOLVED, true, false, true));
        assertEquals(EnumSet.of(IN_PROGRESS, WAITING_FOR_USER), targets(REOPENED, true, false, true));
    }

    @Test
    void closedIsTerminalForEveryone() {
        assertTrue(targets(CLOSED, true, true, true).isEmpty());
        ApiException ex = assertThrows(ApiException.class,
                () -> TicketWorkflow.assertTransition(CLOSED, REOPENED, true, true, true));
        assertEquals(ErrorCode.INVALID_STATE_TRANSITION, ex.code());
    }

    @Test
    void everyEdgeNotInTheTableIsRejectedForStaff() {
        Set<String> legal = Set.of("NEW>TRIAGED", "TRIAGED>IN_PROGRESS", "TRIAGED>WAITING_FOR_USER",
                "IN_PROGRESS>WAITING_FOR_USER", "IN_PROGRESS>RESOLVED", "WAITING_FOR_USER>IN_PROGRESS",
                "WAITING_FOR_USER>RESOLVED", "RESOLVED>CLOSED", "RESOLVED>REOPENED", "REOPENED>IN_PROGRESS",
                "REOPENED>WAITING_FOR_USER");
        int checked = 0;
        for (TicketStatus from : TicketStatus.values()) {
            for (TicketStatus to : TicketStatus.values()) {
                boolean shouldBeLegal = legal.contains(from + ">" + to);
                if (shouldBeLegal) {
                    TicketWorkflow.assertTransition(from, to, true, false, true); // must not throw
                } else {
                    ApiException ex = assertThrows(ApiException.class,
                            () -> TicketWorkflow.assertTransition(from, to, true, false, true), from + ">" + to);
                    assertEquals(ErrorCode.INVALID_STATE_TRANSITION, ex.code());
                }
                checked++;
            }
        }
        assertEquals(49, checked);
    }

    @Test
    void skippingStatesIsRejected() {
        assertThrows(ApiException.class, () -> TicketWorkflow.assertTransition(NEW, RESOLVED, true, false, true));
        assertThrows(ApiException.class, () -> TicketWorkflow.assertTransition(NEW, IN_PROGRESS, true, false, true));
        assertThrows(ApiException.class, () -> TicketWorkflow.assertTransition(IN_PROGRESS, CLOSED, true, false, true));
    }

    // ---- requester ---------------------------------------------------------------------------

    @Test
    void requesterMayOnlyConfirmOrReopenAResolvedTicket() {
        assertEquals(EnumSet.of(CLOSED, REOPENED), targets(RESOLVED, false, true, true));
        for (TicketStatus status : EnumSet.of(NEW, TRIAGED, IN_PROGRESS, WAITING_FOR_USER, REOPENED, CLOSED)) {
            assertTrue(targets(status, false, true, true).isEmpty(), "requester must have no option in " + status);
        }
    }

    @Test
    void requesterLabelsDifferFromStaffLabels() {
        List<Option> asRequester = TicketWorkflow.optionsFor(RESOLVED, false, true, true);
        assertTrue(asRequester.stream().anyMatch(o -> o.to() == CLOSED && o.label().equals("Confirm resolution")));
        assertTrue(asRequester.stream().anyMatch(o -> o.to() == REOPENED && o.label().equals("Reopen request")));
        List<Option> asStaff = TicketWorkflow.optionsFor(RESOLVED, true, false, true);
        assertTrue(asStaff.stream().anyMatch(o -> o.to() == CLOSED && o.label().equals("Close ticket")));
    }

    @Test
    void requesterCannotReopenAfterTheWindowButStaffCan() {
        assertEquals(EnumSet.of(CLOSED), targets(RESOLVED, false, true, false));
        ApiException ex = assertThrows(ApiException.class,
                () -> TicketWorkflow.assertTransition(RESOLVED, REOPENED, false, true, false));
        assertEquals(ErrorCode.BUSINESS_RULE_VIOLATION, ex.code());
        assertEquals(REOPENED, TicketWorkflow.assertTransition(RESOLVED, REOPENED, true, false, false).to());
    }

    @Test
    void requesterIsForbiddenFromStaffTransitions() {
        ApiException ex = assertThrows(ApiException.class,
                () -> TicketWorkflow.assertTransition(NEW, TRIAGED, false, true, true));
        assertEquals(ErrorCode.ACCESS_DENIED, ex.code());
        ex = assertThrows(ApiException.class,
                () -> TicketWorkflow.assertTransition(IN_PROGRESS, RESOLVED, false, true, true));
        assertEquals(ErrorCode.ACCESS_DENIED, ex.code());
    }

    @Test
    void someoneWhoIsNeitherStaffNorRequesterHasNoOptions() {
        for (TicketStatus status : TicketStatus.values()) {
            assertTrue(targets(status, false, false, true).isEmpty());
        }
    }

    // ---- requirements -----------------------------------------------------------------------

    @Test
    void askingTheRequesterAndReopeningNeedAComment() {
        assertTrue(TicketWorkflow.assertTransition(IN_PROGRESS, WAITING_FOR_USER, true, false, true).requiresComment());
        assertTrue(TicketWorkflow.assertTransition(RESOLVED, REOPENED, true, false, true).requiresComment());
        assertTrue(TicketWorkflow.assertTransition(RESOLVED, REOPENED, false, true, true).requiresComment());
        assertFalse(TicketWorkflow.assertTransition(TRIAGED, IN_PROGRESS, true, false, true).requiresComment());
    }

    @Test
    void resolvingNeedsAResolutionSummary() {
        assertTrue(TicketWorkflow.assertTransition(IN_PROGRESS, RESOLVED, true, false, true).requiresResolutionSummary());
        assertTrue(TicketWorkflow.assertTransition(WAITING_FOR_USER, RESOLVED, true, false, true).requiresResolutionSummary());
        assertFalse(TicketWorkflow.assertTransition(RESOLVED, CLOSED, true, false, true).requiresResolutionSummary());
    }

    @Test
    void onlyStartingWorkNeedsAnAssignee() {
        assertTrue(TicketWorkflow.requiresAssignee(IN_PROGRESS));
        assertFalse(TicketWorkflow.requiresAssignee(RESOLVED));
        assertFalse(TicketWorkflow.requiresAssignee(WAITING_FOR_USER));
    }

    // ---- automatic transitions and SLA hooks ----------------------------------------------------

    @Test
    void assigningANewTicketTriagesIt() {
        assertEquals(Optional.of(TRIAGED), TicketWorkflow.statusAfterAssignment(NEW));
        assertEquals(Optional.empty(), TicketWorkflow.statusAfterAssignment(IN_PROGRESS));
        assertEquals(Optional.empty(), TicketWorkflow.statusAfterAssignment(RESOLVED));
    }

    @Test
    void requesterReplyResumesWorkOnlyWhenWaiting() {
        assertEquals(Optional.of(IN_PROGRESS), TicketWorkflow.statusAfterRequesterReply(WAITING_FOR_USER));
        assertEquals(Optional.empty(), TicketWorkflow.statusAfterRequesterReply(RESOLVED));
        assertEquals(Optional.empty(), TicketWorkflow.statusAfterRequesterReply(NEW));
    }

    @Test
    void slaClockRulesFollowTheStatus() {
        assertTrue(TicketWorkflow.pausesResolutionClock(WAITING_FOR_USER));
        assertFalse(TicketWorkflow.pausesResolutionClock(IN_PROGRESS));
        assertTrue(TicketWorkflow.finishesResolutionClock(RESOLVED));
        assertTrue(TicketWorkflow.finishesResolutionClock(CLOSED));
        assertFalse(TicketWorkflow.finishesResolutionClock(REOPENED));
    }

    // ---- reopen window ----------------------------------------------------------------------------

    @Test
    void reopenWindowIsMeasuredFromResolution() {
        Instant resolvedAt = Instant.parse("2026-03-01T10:00:00Z");
        assertTrue(TicketWorkflow.isReopenWindowOpen(resolvedAt, Instant.parse("2026-03-08T10:00:00Z"), 7));
        assertFalse(TicketWorkflow.isReopenWindowOpen(resolvedAt, Instant.parse("2026-03-08T10:00:01Z"), 7));
    }

    @Test
    void reopenWindowIsClosedWithoutResolutionTimeOrWithZeroDays() {
        assertFalse(TicketWorkflow.isReopenWindowOpen(null, Instant.now(), 7));
        assertFalse(TicketWorkflow.isReopenWindowOpen(Instant.now(), Instant.now(), 0));
    }

    @Test
    void statusLabelIsReadable() {
        assertEquals("Waiting for user", TicketWorkflow.label(WAITING_FOR_USER));
        assertEquals("New", TicketWorkflow.label(NEW));
    }

    @Test
    void openStatesExcludeResolvedAndClosed() {
        assertEquals(EnumSet.of(NEW, TRIAGED, IN_PROGRESS, WAITING_FOR_USER, REOPENED), TicketStatus.openStates());
        assertFalse(RESOLVED.isOpen());
        assertFalse(CLOSED.isOpen());
        assertTrue(CLOSED.isTerminal());
        assertFalse(RESOLVED.isTerminal());
    }
}
