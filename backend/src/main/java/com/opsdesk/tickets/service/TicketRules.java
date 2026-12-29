package com.opsdesk.tickets.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.util.Texts;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.PriorityMatrix;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketWorkflow;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Small business rules of the ticket commands that need no database, so that they can be tested exhaustively.
 */
public final class TicketRules {

    private TicketRules() {}

    /**
     * The outcome of an edit of priority, impact and urgency.
     *
     * @param manualOverride the new priority was chosen by the agent and differs from what impact and urgency produce
     */
    public record PriorityPlan(Level impact, Level urgency, Priority priority, boolean priorityChanged,
                               boolean impactChanged, boolean urgencyChanged, boolean manualOverride) {
        public boolean changesAnything() {
            return priorityChanged || impactChanged || urgencyChanged;
        }
    }

    /**
     * Priority follows impact and urgency (the ITIL matrix) unless an agent explicitly picks another value, which needs
     * a reason. An explicit priority that equals the current one is not a change: a form that always sends every field
     * never forces a reason, and a changed impact or urgency then moves the priority along with the matrix.
     */
    public static PriorityPlan planPriority(Priority currentPriority, Level currentImpact, Level currentUrgency,
                                            Priority requestedPriority, Level requestedImpact, Level requestedUrgency,
                                            String reason) {
        Level impact = requestedImpact != null ? requestedImpact : currentImpact;
        Level urgency = requestedUrgency != null ? requestedUrgency : currentUrgency;
        boolean impactChanged = impact != currentImpact;
        boolean urgencyChanged = urgency != currentUrgency;
        Priority derived = PriorityMatrix.priorityFor(impact, urgency);

        Priority target = currentPriority;
        boolean manual = false;
        if (requestedPriority != null && requestedPriority != currentPriority) {
            target = requestedPriority;
            manual = requestedPriority != derived;
            if (manual && Texts.isBlank(reason)) {
                throw ApiException.validation("reason", "Say why the priority is " + requestedPriority.name().toLowerCase()
                        + " although impact and urgency suggest " + derived.name().toLowerCase() + ".");
            }
        } else if (impactChanged || urgencyChanged) {
            target = derived;
        }
        return new PriorityPlan(impact, urgency, target, target != currentPriority, impactChanged, urgencyChanged,
                manual);
    }

    /**
     * What a new comment does to the ticket.
     *
     * @param firstStaffResponse the comment is the first public answer of someone other than the requester (stops the
     *                           first-response SLA clock)
     * @param statusAfter        the status once the comment is stored
     */
    public record CommentPlan(boolean firstStaffResponse, TicketStatus statusAfter) {}

    /**
     * @param applyReplyRule true for a plain comment (a requester's public reply to a ticket that waits for them puts
     *                       it back to work); false when the comment is part of an explicit status change
     */
    public static CommentPlan planComment(TicketStatus status, CommentVisibility visibility, boolean byRequester,
                                          boolean firstResponseAlreadyRecorded, boolean applyReplyRule) {
        boolean publicComment = visibility == CommentVisibility.PUBLIC;
        boolean firstStaffResponse = publicComment && !byRequester && !firstResponseAlreadyRecorded;
        TicketStatus after = status;
        if (applyReplyRule && publicComment && byRequester) {
            after = TicketWorkflow.statusAfterRequesterReply(status).orElse(status);
        }
        return new CommentPlan(firstStaffResponse, after);
    }

    /** Nothing can be added to a closed ticket. */
    public static void assertCommentable(TicketStatus status) {
        if (status.isTerminal()) {
            throw ApiException.businessRule("This request is closed. Please open a new request if you still need help.");
        }
    }

    /** Resolved tickets whose resolution time lies before this instant are closed automatically. */
    public static Instant autoCloseCutoff(Instant now, int afterDays) {
        return now.minus(afterDays, ChronoUnit.DAYS);
    }
}
