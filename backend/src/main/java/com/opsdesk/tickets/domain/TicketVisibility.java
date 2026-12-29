package com.opsdesk.tickets.domain;

import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The one definition of "which tickets may this person see, and what part of them".
 *
 * <ul>
 *   <li>TICKET_VIEW_ALL (administrators): every ticket.
 *   <li>TICKET_VIEW_OWN (everyone who can raise tickets): tickets they requested.
 *   <li>TICKET_VIEW_TEAM (agents, team leads): tickets assigned to them and tickets of the teams they belong to.
 * </ul>
 * A ticket outside these rules does not exist as far as the caller is concerned: services answer 404, not 403.
 *
 * <p>Internal notes, internal attachments and internal events are only shown to staff who work the ticket, and never
 * to its requester — even when the requester also holds a staff role.
 *
 * <p>Use {@link #canView}/{@link #canSeeInternal} for a ticket you have loaded and {@link #scope} to restrict an SQL
 * query; both implement the same rules.
 */
public final class TicketVisibility {

    private TicketVisibility() {}

    public static boolean canView(AppUser viewer, Ticket ticket) {
        return canView(viewer, ticket.getRequesterId(), ticket.getAssigneeId(), ticket.getTeamId());
    }

    public static boolean canView(AppUser viewer, UUID requesterId, UUID assigneeId, UUID teamId) {
        if (viewer.has(Permission.TICKET_VIEW_ALL)) {
            return true;
        }
        if (viewer.has(Permission.TICKET_VIEW_OWN) && viewer.getId().equals(requesterId)) {
            return true;
        }
        return isTeamStaff(viewer, assigneeId, teamId);
    }

    /** The viewer works on this ticket as staff: administrator, its assignee, or a member of its team. */
    public static boolean isStaffFor(AppUser viewer, UUID assigneeId, UUID teamId) {
        return viewer.has(Permission.TICKET_VIEW_ALL) || isTeamStaff(viewer, assigneeId, teamId);
    }

    public static boolean isStaffFor(AppUser viewer, Ticket ticket) {
        return isStaffFor(viewer, ticket.getAssigneeId(), ticket.getTeamId());
    }

    /** May the viewer read internal notes, internal attachments and internal events of this ticket? */
    public static boolean canSeeInternal(AppUser viewer, Ticket ticket) {
        return canSeeInternal(viewer, ticket.getRequesterId(), ticket.getAssigneeId(), ticket.getTeamId());
    }

    public static boolean canSeeInternal(AppUser viewer, UUID requesterId, UUID assigneeId, UUID teamId) {
        return viewer.has(Permission.TICKET_COMMENT_INTERNAL)
                && !viewer.getId().equals(requesterId)
                && isStaffFor(viewer, assigneeId, teamId);
    }

    /**
     * May the viewer assign this ticket to another agent or move it to another team? Team leads for the teams they lead,
     * administrators everywhere.
     */
    public static boolean canAssignOthers(AppUser viewer, UUID teamId) {
        if (!viewer.has(Permission.TICKET_ASSIGN_TEAM)) {
            return false;
        }
        return viewer.has(Permission.TICKET_VIEW_ALL) || viewer.leads(teamId);
    }

    private static boolean isTeamStaff(AppUser viewer, UUID assigneeId, UUID teamId) {
        if (!viewer.has(Permission.TICKET_VIEW_TEAM)) {
            return false;
        }
        return viewer.getId().equals(assigneeId) || viewer.isMemberOf(teamId);
    }

    // ---- SQL -------------------------------------------------------------------------------

    /** A WHERE-clause fragment plus the named parameters it uses. Merge {@link #params()} into the query's parameters. */
    public record Scope(String sql, Map<String, Object> params) {}

    /**
     * The visibility rules as SQL for a tickets table aliased {@code alias}. Always AND it into the WHERE clause:
     * <pre>
     *   Scope scope = TicketVisibility.scope(viewer, "t");
     *   jdbc.sql("SELECT ... FROM tickets t WHERE " + scope.sql() + " AND ...").params(scope.params())...
     * </pre>
     * Uses the parameter names {@code viewerId} and {@code viewerTeamIds}.
     */
    public static Scope scope(AppUser viewer, String alias) {
        if (viewer.has(Permission.TICKET_VIEW_ALL)) {
            return new Scope("TRUE", Map.of());
        }
        List<String> parts = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        if (viewer.has(Permission.TICKET_VIEW_OWN)) {
            parts.add(alias + ".requester_id = :viewerId");
            params.put("viewerId", viewer.getId());
        }
        if (viewer.has(Permission.TICKET_VIEW_TEAM)) {
            parts.add(alias + ".assignee_id = :viewerId");
            params.put("viewerId", viewer.getId());
            if (!viewer.getMemberTeamIds().isEmpty()) {
                parts.add(alias + ".team_id IN (:viewerTeamIds)");
                params.put("viewerTeamIds", List.copyOf(viewer.getMemberTeamIds()));
            }
        }
        if (parts.isEmpty()) {
            return new Scope("FALSE", Map.of());
        }
        return new Scope("(" + String.join(" OR ", parts) + ")", params);
    }
}
