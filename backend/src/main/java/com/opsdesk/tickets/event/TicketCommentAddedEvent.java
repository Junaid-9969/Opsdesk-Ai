package com.opsdesk.tickets.event;

import com.opsdesk.tickets.domain.CommentVisibility;
import java.time.Instant;
import java.util.UUID;

/**
 * A comment or internal note was added.
 *
 * @param byRequester        the author is the ticket's requester
 * @param firstStaffResponse this is the first PUBLIC comment by someone other than the requester: it stops the
 *                           first-response SLA clock (the tickets module has already set first_response_at)
 */
public record TicketCommentAddedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, UUID commentId, CommentVisibility visibility,
        boolean byRequester, boolean firstStaffResponse)
        implements TicketDomainEvent {}
