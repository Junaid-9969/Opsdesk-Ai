package com.opsdesk.sla.calc;

import com.opsdesk.sla.api.SlaClockDto;
import com.opsdesk.sla.api.SlaState;
import com.opsdesk.sla.api.SlaSummaryDto;
import java.time.Instant;
import java.util.Optional;

/**
 * Turns a stored row into what the user sees, <em>as of now</em>: a clock whose deadline has passed is shown as breached
 * even when the scheduled check has not run yet, so a ticket detail is never stale.
 */
public final class SlaStateEvaluator {

    private SlaStateEvaluator() {}

    /**
     * @param firstResponseDone the ticket has had its first public staff response
     * @param resolutionDone    the ticket is resolved or closed
     * @return empty when no policy applied to the ticket
     */
    public static Optional<SlaSummaryDto> summarize(SlaRow row, Instant now, WorkSchedule schedule,
                                                    boolean firstResponseDone, boolean resolutionDone) {
        if (!row.hasSla()) {
            return Optional.empty();
        }
        SlaClockDto first = clock(row.frState, row.frDueAt, row.frWarnAt, row.frMetAt, row.frBreachedAt,
                firstResponseDone, now, schedule);
        SlaClockDto resolution = clock(row.resState, row.resDueAt, row.resWarnAt, row.resMetAt, row.resBreachedAt,
                resolutionDone, now, schedule);
        SlaState worst = worst(first.state(), resolution.state());
        return Optional.of(new SlaSummaryDto(row.policyName, worst, resolution.state() == SlaState.PAUSED, first, resolution));
    }

    static SlaClockDto clock(SlaState stored, Instant due, Instant warn, Instant met, Instant breached,
                             boolean finished, Instant now, WorkSchedule schedule) {
        switch (stored) {
            case NONE:
                return new SlaClockDto(null, SlaState.NONE, null, null, null);
            case MET:
                return new SlaClockDto(due, SlaState.MET, met, null, null);
            case PAUSED:
                return new SlaClockDto(null, SlaState.PAUSED, null, null, null);
            case BREACHED:
                return new SlaClockDto(due, SlaState.BREACHED, null, breached, finished ? null : overdue(due, now, schedule));
            default:
                break;
        }
        if (due != null && !now.isBefore(due)) {
            return new SlaClockDto(due, SlaState.BREACHED, null, due, finished ? null : overdue(due, now, schedule));
        }
        boolean atRisk = stored == SlaState.AT_RISK || (warn != null && !now.isBefore(warn));
        Long remaining = due == null ? null : BusinessTime.minutesBetween(schedule, now, due);
        return new SlaClockDto(due, atRisk ? SlaState.AT_RISK : SlaState.ON_TRACK, null, null, remaining);
    }

    /** Negative, and at least -1, so that an overdue clock never reads as "0 minutes left". */
    private static Long overdue(Instant due, Instant now, WorkSchedule schedule) {
        if (due == null) {
            return null;
        }
        return -Math.max(1, BusinessTime.minutesBetween(schedule, due, now));
    }

    /** BREACHED > AT_RISK > PAUSED > ON_TRACK > MET > NONE. */
    public static SlaState worst(SlaState a, SlaState b) {
        return rank(a) >= rank(b) ? a : b;
    }

    private static int rank(SlaState state) {
        return switch (state) {
            case BREACHED -> 5;
            case AT_RISK -> 4;
            case PAUSED -> 3;
            case ON_TRACK -> 2;
            case MET -> 1;
            case NONE -> 0;
        };
    }
}
