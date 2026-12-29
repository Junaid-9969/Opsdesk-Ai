package com.opsdesk.tickets.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.PriorityMatrix;
import com.opsdesk.tickets.domain.TicketStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TicketRulesTest {

    // ---- priority ----

    @Test
    void nothingRequestedChangesNothing() {
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.MEDIUM, Level.MEDIUM, Level.MEDIUM,
                null, null, null, null);
        assertFalse(plan.changesAnything());
        assertEquals(Priority.MEDIUM, plan.priority());
    }

    @Test
    void aChangedImpactMovesThePriorityAlongWithTheMatrix() {
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.MEDIUM, Level.MEDIUM, Level.MEDIUM,
                null, Level.HIGH, null, null);
        assertEquals(PriorityMatrix.priorityFor(Level.HIGH, Level.MEDIUM), plan.priority());
        assertTrue(plan.priorityChanged());
        assertTrue(plan.impactChanged());
        assertFalse(plan.urgencyChanged());
        assertFalse(plan.manualOverride());
    }

    @Test
    void anImpactChangeThatLeavesThePriorityUnchangedIsStillAChange() {
        // MEDIUM/LOW and LOW/LOW both give LOW
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.LOW, Level.MEDIUM, Level.LOW,
                null, Level.LOW, null, null);
        assertFalse(plan.priorityChanged());
        assertTrue(plan.impactChanged());
        assertTrue(plan.changesAnything());
    }

    @Test
    void aPriorityThatDiffersFromTheMatrixNeedsAReason() {
        ApiException error = assertThrows(ApiException.class, () -> TicketRules.planPriority(Priority.MEDIUM,
                Level.MEDIUM, Level.MEDIUM, Priority.CRITICAL, null, null, "  "));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("reason", error.fieldErrors().get(0).field());
    }

    @Test
    void aReasonMakesAManualOverrideValid() {
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.MEDIUM, Level.MEDIUM, Level.MEDIUM,
                Priority.CRITICAL, null, null, "The CEO is affected");
        assertEquals(Priority.CRITICAL, plan.priority());
        assertTrue(plan.priorityChanged());
        assertTrue(plan.manualOverride());
    }

    @Test
    void aPriorityThatEqualsTheMatrixResultIsNotAnOverrideAndNeedsNoReason() {
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.LOW, Level.LOW, Level.LOW,
                Priority.CRITICAL, Level.HIGH, Level.HIGH, null);
        assertEquals(Priority.CRITICAL, plan.priority());
        assertFalse(plan.manualOverride());
    }

    @Test
    void aFormThatResendsTheUnchangedOverriddenPriorityNeedsNoReason() {
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.CRITICAL, Level.LOW, Level.LOW,
                Priority.CRITICAL, Level.LOW, Level.LOW, null);
        assertFalse(plan.changesAnything());
        assertEquals(Priority.CRITICAL, plan.priority());
    }

    @Test
    void aFormThatResendsTheCurrentPriorityWithAChangedUrgencyFollowsTheMatrix() {
        TicketRules.PriorityPlan plan = TicketRules.planPriority(Priority.MEDIUM, Level.MEDIUM, Level.MEDIUM,
                Priority.MEDIUM, null, Level.HIGH, null);
        assertEquals(PriorityMatrix.priorityFor(Level.MEDIUM, Level.HIGH), plan.priority());
        assertFalse(plan.manualOverride());
    }

    // ---- comments ----

    @Test
    void theFirstPublicStaffCommentIsTheFirstResponse() {
        TicketRules.CommentPlan plan = TicketRules.planComment(TicketStatus.IN_PROGRESS, CommentVisibility.PUBLIC,
                false, false, true);
        assertTrue(plan.firstStaffResponse());
        assertEquals(TicketStatus.IN_PROGRESS, plan.statusAfter());
    }

    @Test
    void aLaterStaffCommentIsNotTheFirstResponse() {
        assertFalse(TicketRules.planComment(TicketStatus.IN_PROGRESS, CommentVisibility.PUBLIC, false, true, true)
                .firstStaffResponse());
    }

    @Test
    void internalNotesAndRequesterCommentsNeverCountAsFirstResponse() {
        assertFalse(TicketRules.planComment(TicketStatus.TRIAGED, CommentVisibility.INTERNAL, false, false, true)
                .firstStaffResponse());
        assertFalse(TicketRules.planComment(TicketStatus.NEW, CommentVisibility.PUBLIC, true, false, true)
                .firstStaffResponse());
    }

    @Test
    void aRequesterReplyPutsAWaitingTicketBackToWork() {
        assertEquals(TicketStatus.IN_PROGRESS, TicketRules.planComment(TicketStatus.WAITING_FOR_USER,
                CommentVisibility.PUBLIC, true, true, true).statusAfter());
    }

    @Test
    void theReplyRuleDoesNotApplyToOtherStatusesOrToStaff() {
        assertEquals(TicketStatus.IN_PROGRESS, TicketRules.planComment(TicketStatus.IN_PROGRESS,
                CommentVisibility.PUBLIC, true, true, true).statusAfter());
        assertEquals(TicketStatus.RESOLVED, TicketRules.planComment(TicketStatus.RESOLVED,
                CommentVisibility.PUBLIC, true, true, true).statusAfter());
        assertEquals(TicketStatus.WAITING_FOR_USER, TicketRules.planComment(TicketStatus.WAITING_FOR_USER,
                CommentVisibility.PUBLIC, false, true, true).statusAfter());
    }

    @Test
    void theReplyRuleCanBeSwitchedOffForCommentsThatBelongToAStatusChange() {
        assertEquals(TicketStatus.WAITING_FOR_USER, TicketRules.planComment(TicketStatus.WAITING_FOR_USER,
                CommentVisibility.PUBLIC, true, true, false).statusAfter());
    }

    @Test
    void nothingCanBeAddedToAClosedTicket() {
        ApiException error = assertThrows(ApiException.class, () -> TicketRules.assertCommentable(TicketStatus.CLOSED));
        assertEquals(ErrorCode.BUSINESS_RULE_VIOLATION, error.code());
        TicketRules.assertCommentable(TicketStatus.RESOLVED);
        TicketRules.assertCommentable(TicketStatus.NEW);
    }

    // ---- auto close ----

    @Test
    void theAutoCloseCutoffIsTheGivenNumberOfDaysBack() {
        assertEquals(Instant.parse("2026-03-03T12:00:00Z"),
                TicketRules.autoCloseCutoff(Instant.parse("2026-03-10T12:00:00Z"), 7));
    }
}
