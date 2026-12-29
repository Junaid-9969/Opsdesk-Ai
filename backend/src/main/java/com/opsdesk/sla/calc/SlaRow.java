package com.opsdesk.sla.calc;

import com.opsdesk.sla.api.SlaState;
import java.time.Instant;
import java.util.UUID;

/**
 * The two clocks of one ticket, exactly as stored in {@code ticket_sla}. A plain data holder so that the planner can
 * be tested without a database: it copies a row, changes the copy and returns it.
 */
public final class SlaRow {

    public UUID ticketId;
    public UUID policyId;
    public String policyName;
    public UUID calendarId;
    public int thresholdPercent = 80;

    public Integer frTargetMinutes;
    public Instant frDueAt;
    public Instant frWarnAt;
    public SlaState frState = SlaState.NONE;
    public Instant frMetAt;
    public Instant frBreachedAt;
    public Instant frWarnedAt;

    public Integer resTargetMinutes;
    public int resConsumedMinutes;
    public Instant resSegmentStartedAt;
    public Instant resDueAt;
    public Instant resWarnAt;
    public SlaState resState = SlaState.NONE;
    public Instant resMetAt;
    public Instant resBreachedAt;
    public Instant resWarnedAt;
    public Instant pausedAt;

    public SlaRow copy() {
        SlaRow c = new SlaRow();
        c.ticketId = ticketId;
        c.policyId = policyId;
        c.policyName = policyName;
        c.calendarId = calendarId;
        c.thresholdPercent = thresholdPercent;
        c.frTargetMinutes = frTargetMinutes;
        c.frDueAt = frDueAt;
        c.frWarnAt = frWarnAt;
        c.frState = frState;
        c.frMetAt = frMetAt;
        c.frBreachedAt = frBreachedAt;
        c.frWarnedAt = frWarnedAt;
        c.resTargetMinutes = resTargetMinutes;
        c.resConsumedMinutes = resConsumedMinutes;
        c.resSegmentStartedAt = resSegmentStartedAt;
        c.resDueAt = resDueAt;
        c.resWarnAt = resWarnAt;
        c.resState = resState;
        c.resMetAt = resMetAt;
        c.resBreachedAt = resBreachedAt;
        c.resWarnedAt = resWarnedAt;
        c.pausedAt = pausedAt;
        return c;
    }

    /** Field-by-field equality, so that callers can skip a write when the planner changed nothing. */
    public boolean sameAs(SlaRow o) {
        return java.util.Arrays.equals(values(), o.values());
    }

    private Object[] values() {
        return new Object[] {ticketId, policyId, policyName, calendarId, thresholdPercent, frTargetMinutes, frDueAt,
                frWarnAt, frState, frMetAt, frBreachedAt, frWarnedAt, resTargetMinutes, resConsumedMinutes,
                resSegmentStartedAt, resDueAt, resWarnAt, resState, resMetAt, resBreachedAt, resWarnedAt, pausedAt};
    }

    /** True when a policy applied to this ticket. */
    public boolean hasSla() {
        return frState != SlaState.NONE || resState != SlaState.NONE;
    }
}
