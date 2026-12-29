package com.opsdesk.tickets.service;

import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.tickets.domain.Ticket;
import com.opsdesk.tickets.domain.TicketVisibility;
import com.opsdesk.tickets.domain.TicketWorkflow;
import com.opsdesk.tickets.dto.TicketActions;
import com.opsdesk.tickets.dto.TransitionOption;
import java.util.List;

/**
 * Works out what one person may do with one ticket, so that the UI can show exactly the buttons that will work. The
 * server enforces every one of these rules again when the action is requested; this class only reports them.
 */
public final class TicketActionsCalculator {

    private TicketActionsCalculator() {}

    public static TicketActions actions(AppUser viewer, Ticket ticket) {
        boolean closed = ticket.getStatus().isTerminal();
        boolean staffForTicket = TicketVisibility.isStaffFor(viewer, ticket);
        boolean canEdit = !closed && viewer.has(Permission.TICKET_EDIT) && staffForTicket;
        boolean canAssign = !closed && TicketVisibility.canAssignOthers(viewer, ticket.getTeamId());
        boolean canAcceptForSelf = viewer.has(Permission.TICKET_ASSIGN_SELF) && ticket.getAssigneeId() == null
                && ticket.getStatus().isOpen() && staffForTicket;
        boolean canCommentPublic = !closed && viewer.has(Permission.TICKET_COMMENT_PUBLIC);
        boolean canCommentInternal = !closed && viewer.has(Permission.TICKET_COMMENT_INTERNAL)
                && TicketVisibility.canSeeInternal(viewer, ticket);
        boolean canAttach = !closed && viewer.has(Permission.TICKET_ATTACH);
        boolean canUseAi = viewer.has(Permission.AI_ASSIST) && staffForTicket;
        return new TicketActions(canEdit, canAssign, canAcceptForSelf, canCommentPublic, canCommentInternal, canAttach,
                canEdit, canUseAi);
    }

    /** The status changes this person may make now; empty when there are none. */
    public static List<TransitionOption> transitions(AppUser viewer, Ticket ticket, boolean reopenWindowOpen) {
        boolean actingAsStaff = viewer.has(Permission.TICKET_TRANSITION) && TicketVisibility.isStaffFor(viewer, ticket);
        boolean actingAsRequester = viewer.getId().equals(ticket.getRequesterId());
        return TicketWorkflow.optionsFor(ticket.getStatus(), actingAsStaff, actingAsRequester, reopenWindowOpen)
                .stream()
                .map(TransitionOption::of)
                .toList();
    }
}
