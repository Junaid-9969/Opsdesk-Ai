package com.opsdesk.tickets.event;

import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketType;
import java.time.Instant;
import java.util.UUID;

/** A new ticket exists (already flushed to the database). SLA starts its clocks; notifications alert the team. */
public record TicketCreatedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, TicketType ticketType, Priority priority)
        implements TicketDomainEvent {}
