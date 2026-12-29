package com.opsdesk.tickets.dto;

/** What the caller may do with a ticket right now; mirrors {@code TicketActions} in api.models.ts. */
public record TicketActions(
        boolean canEdit,
        boolean canAssign,
        boolean canAcceptForSelf,
        boolean canCommentPublic,
        boolean canCommentInternal,
        boolean canAttach,
        boolean canLinkTickets,
        boolean canUseAi) {}
