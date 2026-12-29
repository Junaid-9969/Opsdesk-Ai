package com.opsdesk.tickets.event;

import com.opsdesk.tickets.domain.Ticket;
import java.util.UUID;

/**
 * The facts about a ticket that listeners need to route a notification or recompute an SLA, captured at the moment the
 * event is published. Carries current values (after the change), never the whole entity.
 */
public record TicketRef(UUID id, String number, String title, UUID requesterId, UUID assigneeId, UUID teamId) {

    public static TicketRef of(Ticket ticket) {
        return new TicketRef(ticket.getId(), ticket.getTicketNumber(), ticket.getTitle(), ticket.getRequesterId(),
                ticket.getAssigneeId(), ticket.getTeamId());
    }
}
