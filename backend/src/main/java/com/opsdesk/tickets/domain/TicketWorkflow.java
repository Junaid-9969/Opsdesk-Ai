package com.opsdesk.tickets.domain;

import static com.opsdesk.tickets.domain.TicketStatus.CLOSED;
import static com.opsdesk.tickets.domain.TicketStatus.IN_PROGRESS;
import static com.opsdesk.tickets.domain.TicketStatus.NEW;
import static com.opsdesk.tickets.domain.TicketStatus.REOPENED;
import static com.opsdesk.tickets.domain.TicketStatus.RESOLVED;
import static com.opsdesk.tickets.domain.TicketStatus.TRIAGED;
import static com.opsdesk.tickets.domain.TicketStatus.WAITING_FOR_USER;

import com.opsdesk.common.error.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The ticket state machine: the single place that says which status changes are legal, who may make them and
 * what each one requires. Services call {@link #assertTransition}; the API returns {@link #optionsFor} so the UI only
 * offers legal buttons — but the UI is a convenience, this class is the rule.
 *
 * <pre>
 *   NEW ──► TRIAGED ──► IN_PROGRESS ──► RESOLVED ──► CLOSED
 *               │          ▲   │            │
 *               │          │   ▼            ▼
 *               └──► WAITING_FOR_USER    REOPENED ──► IN_PROGRESS / WAITING_FOR_USER
 *                          │                 (WAITING_FOR_USER may also go straight to RESOLVED)
 *                          └──► IN_PROGRESS
 * </pre>
 *
 * Who acts
 * <ul>
 *   <li><b>Staff</b> (an agent or lead who handles the ticket, or an administrator) performs every transition.
 *   <li>The <b>requester</b> may only confirm a resolution (RESOLVED → CLOSED) or reopen it (RESOLVED → REOPENED) and
 *       only within the configured reopen window.
 *   <li>CLOSED is final. A requester whose problem returns after that opens a new ticket.
 * </ul>
 *
 * Requirements
 * <ul>
 *   <li>Asking the requester for information (→ WAITING_FOR_USER) and reopening both need a public comment explaining why.
 *   <li>Resolving needs a resolution summary.
 *   <li>Starting work (→ IN_PROGRESS) needs an assignee; the service assigns the acting agent when there is none.
 * </ul>
 *
 * Automatic transitions: assigning a NEW ticket moves it to TRIAGED ({@link #statusAfterAssignment}); a public comment
 * from the requester on a ticket that is WAITING_FOR_USER moves it back to IN_PROGRESS ({@link #statusAfterRequesterReply}).
 */
public final class TicketWorkflow {

    /** A transition offered to (or requested by) a particular caller. Serialised as-is in the ticket detail. */
    public record Option(TicketStatus to, String label, boolean requiresComment, boolean requiresResolutionSummary) {}

    private record Rule(TicketStatus from, TicketStatus to, boolean staff, boolean requester,
                        String staffLabel, String requesterLabel, boolean requiresComment,
                        boolean requiresResolutionSummary) {

        Option optionFor(boolean asStaff) {
            return new Option(to, asStaff ? staffLabel : requesterLabel, requiresComment, requiresResolutionSummary);
        }
    }

    private static final List<Rule> RULES = List.of(
            new Rule(NEW, TRIAGED, true, false, "Mark as triaged", null, false, false),
            new Rule(TRIAGED, IN_PROGRESS, true, false, "Start work", null, false, false),
            new Rule(TRIAGED, WAITING_FOR_USER, true, false, "Ask requester for information", null, true, false),
            new Rule(IN_PROGRESS, WAITING_FOR_USER, true, false, "Ask requester for information", null, true, false),
            new Rule(IN_PROGRESS, RESOLVED, true, false, "Resolve ticket", null, false, true),
            new Rule(WAITING_FOR_USER, IN_PROGRESS, true, false, "Resume work", null, false, false),
            new Rule(WAITING_FOR_USER, RESOLVED, true, false, "Resolve ticket", null, false, true),
            new Rule(RESOLVED, CLOSED, true, true, "Close ticket", "Confirm resolution", false, false),
            new Rule(RESOLVED, REOPENED, true, true, "Reopen ticket", "Reopen request", true, false),
            new Rule(REOPENED, IN_PROGRESS, true, false, "Resume work", null, false, false),
            new Rule(REOPENED, WAITING_FOR_USER, true, false, "Ask requester for information", null, true, false));

    private TicketWorkflow() {}

    /**
     * The transitions available from {@code from} to a caller who acts as staff and/or as the requester.
     *
     * @param reopenWindowOpen whether the requester may still reopen (see {@link #isReopenWindowOpen})
     */
    public static List<Option> optionsFor(TicketStatus from, boolean actingAsStaff, boolean actingAsRequester,
                                          boolean reopenWindowOpen) {
        List<Option> options = new ArrayList<>();
        for (Rule rule : RULES) {
            if (rule.from() != from) {
                continue;
            }
            boolean staffAllowed = actingAsStaff && rule.staff();
            boolean requesterAllowed = actingAsRequester && rule.requester() && (rule.to() != REOPENED || reopenWindowOpen);
            if (staffAllowed || requesterAllowed) {
                options.add(rule.optionFor(staffAllowed));
            }
        }
        return options;
    }

    /**
     * Validates one requested transition and returns what it requires.
     *
     * @throws ApiException INVALID_STATE_TRANSITION (409) when the state machine has no such edge, ACCESS_DENIED
     *                      (403) when the edge exists but not for this caller, BUSINESS_RULE_VIOLATION (422) when the
     *                      requester's reopen window has closed
     */
    public static Option assertTransition(TicketStatus from, TicketStatus to, boolean actingAsStaff,
                                          boolean actingAsRequester, boolean reopenWindowOpen) {
        if (from.isTerminal()) {
            throw ApiException.invalidTransition("A closed ticket cannot be changed. Please open a new request.");
        }
        Rule rule = RULES.stream()
                .filter(r -> r.from() == from && r.to() == to)
                .findFirst()
                .orElseThrow(() -> ApiException.invalidTransition(
                        "A ticket cannot move from " + label(from) + " to " + label(to) + "."));
        boolean staffAllowed = actingAsStaff && rule.staff();
        boolean requesterAllowed = actingAsRequester && rule.requester();
        if (!staffAllowed && !requesterAllowed) {
            throw ApiException.forbidden("You are not allowed to make this change.");
        }
        if (!staffAllowed && to == REOPENED && !reopenWindowOpen) {
            throw ApiException.businessRule(
                    "This request can no longer be reopened because the reopen period has ended. Please open a new request.");
        }
        return rule.optionFor(staffAllowed);
    }

    /** True while a requester may still reopen a resolved ticket. A window of 0 days means requesters cannot reopen. */
    public static boolean isReopenWindowOpen(Instant resolvedAt, Instant now, int windowDays) {
        if (resolvedAt == null || windowDays <= 0) {
            return false;
        }
        return !now.isAfter(resolvedAt.plus(Duration.ofDays(windowDays)));
    }

    /** Assigning an unassigned NEW ticket means somebody now owns it, so it counts as triaged. */
    public static Optional<TicketStatus> statusAfterAssignment(TicketStatus current) {
        return current == NEW ? Optional.of(TRIAGED) : Optional.empty();
    }

    /** The requester answered a question: work resumes. */
    public static Optional<TicketStatus> statusAfterRequesterReply(TicketStatus current) {
        return current == WAITING_FOR_USER ? Optional.of(IN_PROGRESS) : Optional.empty();
    }

    /** Doing work on a ticket requires an owner. */
    public static boolean requiresAssignee(TicketStatus to) {
        return to == IN_PROGRESS;
    }

    /** The resolution SLA clock is paused while the team waits for the requester. */
    public static boolean pausesResolutionClock(TicketStatus status) {
        return status == WAITING_FOR_USER;
    }

    /** The resolution SLA clock is finished (met or breached) once the ticket is resolved. */
    public static boolean finishesResolutionClock(TicketStatus status) {
        return status == RESOLVED || status == CLOSED;
    }

    /** Human wording of a status for messages: "WAITING_FOR_USER" -> "Waiting for user". */
    public static String label(TicketStatus status) {
        String lower = status.name().toLowerCase().replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }
}
