package com.opsdesk.tickets.event;

import java.time.Instant;
import java.util.UUID;

/**
 * The assignee and/or the team changed. The new values are in {@code ticket()}; the previous ones are carried here.
 * A change of team does not change SLA policy (policies depend on type and priority only).
 */
public record TicketAssignmentChangedEvent(
        TicketRef ticket, UUID actorId, Instant occurredAt, UUID previousAssigneeId, UUID previousTeamId)
        implements TicketDomainEvent {

    public boolean assigneeChanged() {
        return !java.util.Objects.equals(previousAssigneeId, ticket.assigneeId());
    }

    public boolean teamChanged() {
        return !java.util.Objects.equals(previousTeamId, ticket.teamId());
    }
}
