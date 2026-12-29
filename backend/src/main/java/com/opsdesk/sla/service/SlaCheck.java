package com.opsdesk.sla.service;

import com.opsdesk.tickets.event.TicketSlaEvent;

/** One of the four checks: which clock, and which transition. Column prefixes are constants, never user input. */
enum SlaCheck {
    FIRST_RESPONSE_WARNING("fr", TicketSlaEvent.Kind.WARNING, TicketSlaEvent.Clock.FIRST_RESPONSE),
    RESOLUTION_WARNING("res", TicketSlaEvent.Kind.WARNING, TicketSlaEvent.Clock.RESOLUTION),
    FIRST_RESPONSE_BREACH("fr", TicketSlaEvent.Kind.BREACHED, TicketSlaEvent.Clock.FIRST_RESPONSE),
    RESOLUTION_BREACH("res", TicketSlaEvent.Kind.BREACHED, TicketSlaEvent.Clock.RESOLUTION);

    final String prefix;
    final TicketSlaEvent.Kind kind;
    final TicketSlaEvent.Clock clock;

    SlaCheck(String prefix, TicketSlaEvent.Kind kind, TicketSlaEvent.Clock clock) {
        this.prefix = prefix;
        this.kind = kind;
        this.clock = clock;
    }

    boolean warning() {
        return kind == TicketSlaEvent.Kind.WARNING;
    }

    /** Tickets that are due for this transition, oldest first. */
    String candidatesSql() {
        return warning()
                ? "SELECT ticket_id FROM ticket_sla WHERE " + prefix + "_state = 'ON_TRACK' AND " + prefix
                        + "_warn_at <= :now AND " + prefix + "_due_at > :now ORDER BY " + prefix + "_warn_at LIMIT :limit"
                : "SELECT ticket_id FROM ticket_sla WHERE " + prefix + "_state IN ('ON_TRACK', 'AT_RISK') AND "
                        + prefix + "_due_at <= :now ORDER BY " + prefix + "_due_at LIMIT :limit";
    }

    /** The transition itself, guarded by the same condition that selected the row. Returns the deadline when it won. */
    String transitionSql() {
        return warning()
                ? "UPDATE ticket_sla SET " + prefix + "_state = 'AT_RISK', " + prefix + "_warned_at = :now, "
                        + "updated_at = :now, version = version + 1 WHERE ticket_id = :id AND " + prefix
                        + "_state = 'ON_TRACK' AND " + prefix + "_warn_at <= :now AND " + prefix
                        + "_due_at > :now RETURNING " + prefix + "_due_at"
                : "UPDATE ticket_sla SET " + prefix + "_state = 'BREACHED', " + prefix + "_breached_at = " + prefix
                        + "_due_at, updated_at = :now, version = version + 1 WHERE ticket_id = :id AND " + prefix
                        + "_state IN ('ON_TRACK', 'AT_RISK') AND " + prefix + "_due_at <= :now RETURNING " + prefix
                        + "_due_at";
    }
}
