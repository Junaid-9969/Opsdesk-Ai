package com.opsdesk.tickets.event;

import java.time.Instant;
import java.util.UUID;

/** An attachment was added or removed. {@code internal} attachments are invisible to the requester. */
public record TicketAttachmentChangedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, boolean added, boolean internal)
        implements TicketDomainEvent {}
