package com.opsdesk.sla.api;

/**
 * State of an SLA clock (and, for a ticket, the worst state of its two clocks). Stored in ticket_sla.fr_state and
 * ticket_sla.res_state (PAUSED applies to the resolution clock only).
 */
public enum SlaState {
    /** No SLA applies (no matching policy, or the ticket predates the policy). */
    NONE,
    ON_TRACK,
    /** The escalation threshold has been crossed but the deadline has not. */
    AT_RISK,
    BREACHED,
    /** The resolution clock is stopped because the team is waiting for the requester. */
    PAUSED,
    /** The target was met. */
    MET
}
