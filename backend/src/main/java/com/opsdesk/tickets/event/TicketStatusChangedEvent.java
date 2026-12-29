package com.opsdesk.tickets.event;

import com.opsdesk.tickets.domain.TicketStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * The status changed. {@code automatic} is true for transitions the system made on its own (assignment moving NEW to
 * TRIAGED, a requester reply resuming work, auto-close).
 */
public record TicketStatusChangedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, TicketStatus from, TicketStatus to, boolean automatic)
        implements TicketDomainEvent {}
