package com.opsdesk.sla.calc;

import com.opsdesk.sla.api.SlaState;
import com.opsdesk.tickets.domain.TicketStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Every change of the two SLA clocks as a pure function {@code (row, event, now, calendar) -> new row + notices}.
 *
 * <p><b>First-response clock</b> starts at creation and never pauses. It stops at the first public staff comment:
 * {@code MET} when that happens before the deadline, {@code BREACHED} otherwise.
 *
 * <p><b>Resolution clock</b> runs while the ticket is open. It <em>consumes</em> working minutes while running, pauses
 * while the ticket waits for the requester, and restarts when the ticket is reopened. Pausing, resuming and
 * re-prioritising all reduce to {@code due = now + (target - consumed)}.
 *
 * <p>A deadline that has passed is always settled as a breach <em>before</em> anything else is applied, whether or not the
 * scheduled check has noticed it yet, so the outcome never depends on when the job happened to run. Once breached, a
 * clock stays breached until the ticket is reopened.
 */
public final class SlaClockPlanner {

    public enum Clock { FIRST_RESPONSE, RESOLUTION }

    public enum NoticeKind { BREACHED, PAUSED, RESUMED }

    /** Something the caller should record in the ticket history and, for breaches, announce. */
    public record Notice(NoticeKind kind, Clock clock, Instant dueAt) {}

    public record Result(SlaRow row, List<Notice> notices) {}

    /** The terms of a policy at the moment a ticket takes them over (a snapshot, so later edits never change a ticket). */
    public record Terms(UUID policyId, String name, UUID calendarId, int firstResponseMinutes, int resolutionMinutes,
                        int thresholdPercent) {}

    private SlaClockPlanner() {}

    // ---- creation -----------------------------------------------------------------------------

    /** The row of a new ticket; with no matching policy it is a row without clocks (state NONE). */
    public static SlaRow create(UUID ticketId, Terms policy, Instant createdAt, WorkSchedule schedule) {
        SlaRow row = new SlaRow();
        row.ticketId = ticketId;
        if (policy == null) {
            return row;
        }
        row.policyId = policy.policyId();
        row.policyName = policy.name();
        row.calendarId = policy.calendarId();
        row.thresholdPercent = policy.thresholdPercent();

        row.frTargetMinutes = policy.firstResponseMinutes();
        row.frDueAt = BusinessTime.addMinutes(schedule, createdAt, policy.firstResponseMinutes());
        row.frWarnAt = BusinessTime.addMinutes(schedule, createdAt,
                BusinessTime.percentOf(policy.firstResponseMinutes(), policy.thresholdPercent()));
        row.frState = SlaState.ON_TRACK;

        row.resTargetMinutes = policy.resolutionMinutes();
        row.resConsumedMinutes = 0;
        row.resSegmentStartedAt = createdAt;
        row.resDueAt = BusinessTime.addMinutes(schedule, createdAt, policy.resolutionMinutes());
        row.resWarnAt = BusinessTime.addMinutes(schedule, createdAt,
                BusinessTime.percentOf(policy.resolutionMinutes(), policy.thresholdPercent()));
        row.resState = SlaState.ON_TRACK;
        return row;
    }

    // ---- first response -----------------------------------------------------------------------

    /** The first public staff comment arrived at {@code at}. Decided by timestamps, not by whether the job already ran. */
    public static Result firstStaffResponse(SlaRow in, Instant at) {
        SlaRow row = in.copy();
        List<Notice> notices = new ArrayList<>();
        finishFirstResponse(row, at, notices);
        return new Result(row, notices);
    }

    private static void finishFirstResponse(SlaRow row, Instant at, List<Notice> notices) {
        if (row.frState != SlaState.ON_TRACK && row.frState != SlaState.AT_RISK) {
            return; // no clock, already met, or already breached: a breach stays a breach
        }
        if (row.frDueAt != null && at.isBefore(row.frDueAt)) {
            row.frState = SlaState.MET;
            row.frMetAt = at;
        } else {
            row.frState = SlaState.BREACHED;
            row.frBreachedAt = row.frDueAt;
            notices.add(new Notice(NoticeKind.BREACHED, Clock.FIRST_RESPONSE, row.frDueAt));
        }
    }

    // ---- status changes -----------------------------------------------------------------------

    public static Result statusChanged(SlaRow in, TicketStatus from, TicketStatus to, Instant now, WorkSchedule schedule) {
        SlaRow row = in.copy();
        List<Notice> notices = new ArrayList<>();
        if (!row.hasSla()) {
            return new Result(row, notices);
        }
        settleResolution(row, now, notices);

        if (to == TicketStatus.REOPENED) {
            restart(row, now, schedule);
        } else if (to == TicketStatus.RESOLVED || to == TicketStatus.CLOSED) {
            finishResolution(row, now);
            // resolving a ticket also answers it, even when nobody commented publicly
            settleFirstResponse(row, now, notices);
            finishFirstResponse(row, now, notices);
        } else if (to == TicketStatus.WAITING_FOR_USER && from != TicketStatus.WAITING_FOR_USER) {
            pause(row, now, schedule, notices);
        } else if (from == TicketStatus.WAITING_FOR_USER) {
            resume(row, now, schedule, notices);
        }
        return new Result(row, notices);
    }

    private static void settleResolution(SlaRow row, Instant now, List<Notice> notices) {
        if (isRunning(row.resState) && row.resDueAt != null && !row.resDueAt.isAfter(now)) {
            row.resState = SlaState.BREACHED;
            row.resBreachedAt = row.resDueAt;
            notices.add(new Notice(NoticeKind.BREACHED, Clock.RESOLUTION, row.resDueAt));
        }
    }

    private static void settleFirstResponse(SlaRow row, Instant now, List<Notice> notices) {
        if (isRunning(row.frState) && row.frDueAt != null && !row.frDueAt.isAfter(now)) {
            row.frState = SlaState.BREACHED;
            row.frBreachedAt = row.frDueAt;
            notices.add(new Notice(NoticeKind.BREACHED, Clock.FIRST_RESPONSE, row.frDueAt));
        }
    }

    private static void pause(SlaRow row, Instant now, WorkSchedule schedule, List<Notice> notices) {
        if (!isRunning(row.resState)) {
            return; // breached, met, none or already paused
        }
        Instant segment = row.resSegmentStartedAt == null ? now : row.resSegmentStartedAt;
        row.resConsumedMinutes += (int) Math.max(0, BusinessTime.minutesBetween(schedule, segment, now));
        row.resSegmentStartedAt = null;
        row.pausedAt = now;
        row.resState = SlaState.PAUSED;
        row.resDueAt = null;
        row.resWarnAt = null;
        notices.add(new Notice(NoticeKind.PAUSED, Clock.RESOLUTION, null));
    }

    private static void resume(SlaRow row, Instant now, WorkSchedule schedule, List<Notice> notices) {
        if (row.resState != SlaState.PAUSED || row.resTargetMinutes == null) {
            return;
        }
        row.resSegmentStartedAt = now;
        row.pausedAt = null;
        scheduleRunning(row, now, schedule);
        notices.add(new Notice(NoticeKind.RESUMED, Clock.RESOLUTION, row.resDueAt));
    }

    /** Sets due, warn and state of the running resolution clock from {@code now}, the target and the consumed minutes. */
    private static void scheduleRunning(SlaRow row, Instant now, WorkSchedule schedule) {
        long target = row.resTargetMinutes;
        long remaining = Math.max(0, target - row.resConsumedMinutes);
        row.resDueAt = BusinessTime.addMinutes(schedule, now, remaining);
        if (row.resWarnedAt != null) {
            row.resState = SlaState.AT_RISK;
            row.resWarnAt = row.resWarnedAt;
        } else {
            long warnTarget = BusinessTime.percentOf(target, row.thresholdPercent);
            row.resState = SlaState.ON_TRACK;
            row.resWarnAt = BusinessTime.addMinutes(schedule, now, Math.max(0, warnTarget - row.resConsumedMinutes));
        }
    }

    private static void finishResolution(SlaRow row, Instant now) {
        if (isRunning(row.resState) || row.resState == SlaState.PAUSED) {
            row.resState = SlaState.MET;
            row.resMetAt = now;
        }
        row.resSegmentStartedAt = null;
        row.pausedAt = null;
    }

    /** A reopened ticket starts a new cycle: nothing consumed, new deadlines; the earlier cycle stays in the history. */
    private static void restart(SlaRow row, Instant now, WorkSchedule schedule) {
        if (row.resTargetMinutes == null) {
            return;
        }
        row.resConsumedMinutes = 0;
        row.resSegmentStartedAt = now;
        row.resMetAt = null;
        row.resBreachedAt = null;
        row.resWarnedAt = null;
        row.pausedAt = null;
        scheduleRunning(row, now, schedule);
    }

    // ---- priority change ----------------------------------------------------------------------

    /**
     * The priority changed and {@code newPolicy} is the policy that now applies (null when none matches, in which case
     * the ticket keeps its current clocks). Only clocks that are still running move; finished clocks and breaches that have
     * already happened stay. The time consumed so far is counted with the old calendar and carried over as is.
     *
     * @param createdAt the creation time of the ticket, from which the first-response deadline is measured
     */
    public static Result reprioritised(SlaRow in, Terms newPolicy, Instant createdAt, Instant now,
                                       WorkSchedule oldSchedule, WorkSchedule newSchedule) {
        SlaRow row = in.copy();
        List<Notice> notices = new ArrayList<>();
        if (!row.hasSla() || newPolicy == null) {
            return new Result(row, notices);
        }
        settleResolution(row, now, notices);
        settleFirstResponse(row, now, notices);

        if (isRunning(row.resState)) {
            Instant segment = row.resSegmentStartedAt == null ? now : row.resSegmentStartedAt;
            row.resConsumedMinutes += (int) Math.max(0, BusinessTime.minutesBetween(oldSchedule, segment, now));
            row.resSegmentStartedAt = now;
        }

        row.policyId = newPolicy.policyId();
        row.policyName = newPolicy.name();
        row.calendarId = newPolicy.calendarId();
        row.thresholdPercent = newPolicy.thresholdPercent();

        if (isRunning(row.frState)) {
            row.frTargetMinutes = newPolicy.firstResponseMinutes();
            row.frDueAt = BusinessTime.addMinutes(newSchedule, createdAt, newPolicy.firstResponseMinutes());
            if (row.frWarnedAt != null) {
                row.frState = SlaState.AT_RISK;
                row.frWarnAt = row.frWarnedAt;
            } else {
                row.frState = SlaState.ON_TRACK;
                row.frWarnAt = BusinessTime.addMinutes(newSchedule, createdAt,
                        BusinessTime.percentOf(newPolicy.firstResponseMinutes(), newPolicy.thresholdPercent()));
            }
        }
        if (isRunning(row.resState)) {
            row.resTargetMinutes = newPolicy.resolutionMinutes();
            scheduleRunning(row, now, newSchedule);
        } else if (row.resState == SlaState.PAUSED) {
            row.resTargetMinutes = newPolicy.resolutionMinutes(); // the deadline is computed when the clock resumes
        }
        // a new, shorter target may already be overdue: settle it now instead of waiting for the next scheduled check
        settleResolution(row, now, notices);
        settleFirstResponse(row, now, notices);
        return new Result(row, notices);
    }

    private static boolean isRunning(SlaState state) {
        return state == SlaState.ON_TRACK || state == SlaState.AT_RISK;
    }
}
