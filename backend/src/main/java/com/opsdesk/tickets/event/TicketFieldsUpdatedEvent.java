package com.opsdesk.tickets.event;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Title, category, tags or links changed. Only the field names are carried, never values. Used for live UI refresh. */
public record TicketFieldsUpdatedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, Set<String> changedFields)
        implements TicketDomainEvent {}
