package com.opsdesk.tickets.event;

import java.time.Instant;
import java.util.UUID;

/**
 * An SLA clock crossed its escalation threshold (WARNING) or its deadline (BREACHED). Published by the SLA module, at
 * most once per clock and kind per ticket, never by the tickets module. {@code actorId()} is always null.
 */
public record TicketSlaEvent(
        TicketRef ticket, Instant occurredAt, Kind kind, Clock clock, Instant dueAt)
        implements TicketDomainEvent {

    public enum Kind { WARNING, BREACHED }

    public enum Clock { FIRST_RESPONSE, RESOLUTION }

    @Override
    public UUID actorId() {
        return null;
    }
}
