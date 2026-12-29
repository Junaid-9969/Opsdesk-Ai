package com.opsdesk.tickets.event;

import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketType;
import java.time.Instant;
import java.util.UUID;

/** The priority changed (through impact/urgency or an override): the SLA module re-evaluates the policy and deadlines. */
public record TicketPriorityChangedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, TicketType ticketType, Priority from, Priority to)
        implements TicketDomainEvent {}
