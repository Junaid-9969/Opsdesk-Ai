package com.opsdesk.tickets.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.common.util.FlatJson;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingKeys;
import com.opsdesk.sla.api.SlaReader;
import com.opsdesk.sla.api.SlaSummaryDto;
import com.opsdesk.tickets.api.TicketSummaryDto;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.Ticket;
import com.opsdesk.tickets.domain.TicketEventType;
import com.opsdesk.tickets.domain.TicketLinkType;
import com.opsdesk.tickets.domain.TicketRepository;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketVisibility;
import com.opsdesk.tickets.domain.TicketWorkflow;
import com.opsdesk.tickets.dto.RelatedTicket;
import com.opsdesk.tickets.dto.TicketActions;
import com.opsdesk.tickets.dto.TicketComment;
import com.opsdesk.tickets.dto.TicketDetail;
import com.opsdesk.tickets.dto.TicketEvent;
import com.opsdesk.tickets.dto.TicketSearchParams;
import com.opsdesk.tickets.dto.TransitionOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Everything that reads tickets: the list, the detail page, comments and history. Every method applies the visibility
 * rules of {@link TicketVisibility}; a ticket the caller may not see does not exist as far as the caller can tell
 * (404, never 403).
 *
 * <p>The summaries shown in lists come from {@link TicketSummaryService}, which dashboards use too.
 */
@Service
@Transactional(readOnly = true)
public class TicketReadService {

    private final JdbcClient jdbc;
    private final TicketRepository tickets;
    private final TicketSummaryService summaries;
    private final RefLookup refs;
    private final AppSettingsService settings;
    private final Clock clock;
    private final ObjectProvider<SlaReader> slaReader;

    public TicketReadService(JdbcClient jdbc, TicketRepository tickets, TicketSummaryService summaries, RefLookup refs,
                             AppSettingsService settings, Clock clock, ObjectProvider<SlaReader> slaReader) {
        this.jdbc = jdbc;
        this.tickets = tickets;
        this.summaries = summaries;
        this.refs = refs;
        this.settings = settings;
        this.clock = clock;
        this.slaReader = slaReader;
    }

    // ---- list ---------------------------------------------------------------------------------

    public PageResponse<TicketSummaryDto> search(AppUser viewer, TicketSearchParams params) {
        TicketListQuery.Built query = TicketListQuery.build(viewer, params, clock.instant());
        long total = jdbc.sql(query.countSql()).params(query.params()).query(Long.class).single();
        List<UUID> ids = total == 0 || query.page().offset() >= total
                ? List.of()
                : jdbc.sql(query.selectSql()).params(query.params()).query(UUID.class).list();
        return PageResponse.of(summaries.byIds(ids, viewer), query.page().page(), query.page().size(), total);
    }


    // ---- detail -------------------------------------------------------------------------------

    /** The ticket if the viewer may see it; otherwise "not found", so that the existence of a ticket is not revealed. */
    public Ticket loadVisible(UUID id, AppUser viewer) {
        return tickets.findById(id)
                .filter(ticket -> TicketVisibility.canView(viewer, ticket))
                .orElseThrow(() -> ApiException.notFound("Ticket"));
    }

    public TicketDetail detail(UUID id, AppUser viewer) {
        return assemble(loadVisible(id, viewer), viewer);
    }

    /** The detail page of a ticket the viewer is already known to see. */
    public TicketDetail assemble(Ticket ticket, AppUser viewer) {
        Instant now = clock.instant();
        Set<UUID> userIds = new HashSet<>();
        userIds.add(ticket.getRequesterId());
        if (ticket.getAssigneeId() != null) {
            userIds.add(ticket.getAssigneeId());
        }
        Map<UUID, UserRef> users = refs.users(userIds, viewer);
        CategoryRef category = ticket.getCategoryId() == null
                ? null : refs.categories(List.of(ticket.getCategoryId())).get(ticket.getCategoryId());
        TeamRef team = ticket.getTeamId() == null
                ? null : refs.teams(List.of(ticket.getTeamId())).get(ticket.getTeamId());

        boolean reopenWindowOpen = TicketWorkflow.isReopenWindowOpen(ticket.getResolvedAt(), now,
                settings.getInt(SettingKeys.REOPEN_WINDOW_DAYS));
        List<TransitionOption> transitions = TicketActionsCalculator.transitions(viewer, ticket, reopenWindowOpen);
        TicketActions actions = TicketActionsCalculator.actions(viewer, ticket);

        return new TicketDetail(ticket.getId(), ticket.getTicketNumber(), ticket.getTitle(), ticket.getDescription(),
                ticket.getTicketType(), ticket.getStatus(), ticket.getPriority(), ticket.getImpact(),
                ticket.getUrgency(), category, team, userRef(users, ticket.getRequesterId()),
                ticket.getAssigneeId() == null ? null : userRef(users, ticket.getAssigneeId()),
                ticket.getTags().stream().sorted().toList(), ticket.getCreatedAt(), ticket.getUpdatedAt(),
                ticket.getFirstResponseAt(), ticket.getResolvedAt(), ticket.getClosedAt(), ticket.getReopenCount(),
                ticket.getResolutionSummary(), slaFor(ticket, viewer), relatedTickets(ticket.getId(), viewer),
                transitions, actions);
    }

    private SlaSummaryDto slaFor(Ticket ticket, AppUser viewer) {
        if (!viewer.has(Permission.SLA_VIEW)) {
            return null;
        }
        SlaReader reader = slaReader.getIfAvailable();
        return reader == null ? null : reader.summaryFor(ticket.getId()).orElse(null);
    }

    private record LinkRow(UUID id, String number, String title, TicketStatus status, UUID requesterId,
                           UUID assigneeId, UUID teamId, TicketLinkType type) {}

    private List<RelatedTicket> relatedTickets(UUID ticketId, AppUser viewer) {
        List<LinkRow> rows = jdbc.sql("""
                        SELECT r.id, r.ticket_number, r.title, r.status, r.requester_id, r.assignee_id, r.team_id,
                               l.link_type
                          FROM ticket_links l
                          JOIN tickets r ON r.id = CASE WHEN l.ticket_id = :id THEN l.related_ticket_id ELSE l.ticket_id END
                         WHERE l.ticket_id = :id OR l.related_ticket_id = :id
                         ORDER BY l.created_at, r.ticket_number
                        """)
                .param("id", ticketId)
                .query((rs, n) -> new LinkRow(Jdbc.uuid(rs, "id"), rs.getString("ticket_number"),
                        rs.getString("title"), Jdbc.enumValue(rs, "status", TicketStatus.class),
                        Jdbc.uuid(rs, "requester_id"), Jdbc.uuid(rs, "assignee_id"), Jdbc.uuid(rs, "team_id"),
                        Jdbc.enumValue(rs, "link_type", TicketLinkType.class)))
                .list();
        List<RelatedTicket> related = new ArrayList<>();
        for (LinkRow row : rows) {
            if (TicketVisibility.canView(viewer, row.requesterId(), row.assigneeId(), row.teamId())) {
                related.add(new RelatedTicket(row.id(), row.number(), row.title(), row.status(), row.type()));
            }
        }
        return related;
    }

    // ---- comments -----------------------------------------------------------------------------

    /** All comments the viewer may read, oldest first. Internal notes only for staff. */
    public List<TicketComment> comments(UUID ticketId, AppUser viewer) {
        Ticket ticket = loadVisible(ticketId, viewer);
        return loadComments(ticket, null, viewer);
    }

    /** One comment of the ticket, if the viewer may read it. */
    public Optional<TicketComment> findComment(Ticket ticket, UUID commentId, AppUser viewer) {
        return loadComments(ticket, commentId, viewer).stream().findFirst();
    }

    private record CommentRow(UUID id, UUID authorId, String body, CommentVisibility visibility, boolean aiAssisted,
                              Instant createdAt) {}

    private List<TicketComment> loadComments(Ticket ticket, UUID onlyCommentId, AppUser viewer) {
        boolean includeInternal = TicketVisibility.canSeeInternal(viewer, ticket);
        StringBuilder sql = new StringBuilder("""
                SELECT id, author_id, body, visibility, ai_assisted, created_at
                  FROM ticket_comments WHERE ticket_id = :ticketId""");
        Map<String, Object> params = new HashMap<>();
        params.put("ticketId", ticket.getId());
        if (onlyCommentId != null) {
            sql.append(" AND id = :commentId");
            params.put("commentId", onlyCommentId);
        }
        if (!includeInternal) {
            sql.append(" AND visibility = 'PUBLIC'");
        }
        sql.append(" ORDER BY created_at, id");
        List<CommentRow> rows = jdbc.sql(sql.toString())
                .params(params)
                .query((rs, n) -> new CommentRow(Jdbc.uuid(rs, "id"), Jdbc.uuid(rs, "author_id"), rs.getString("body"),
                        Jdbc.enumValue(rs, "visibility", CommentVisibility.class), rs.getBoolean("ai_assisted"),
                        Jdbc.instant(rs, "created_at")))
                .list();
        Set<UUID> authorIds = new HashSet<>();
        rows.forEach(row -> authorIds.add(row.authorId()));
        Map<UUID, UserRef> authors = refs.users(authorIds, viewer);
        return rows.stream()
                .map(row -> new TicketComment(row.id(), userRef(authors, row.authorId()), row.body(), row.visibility(),
                        row.aiAssisted(), row.createdAt()))
                .toList();
    }

    // ---- history ------------------------------------------------------------------------------

    private record EventRow(UUID id, TicketEventType type, UUID actorId, CommentVisibility visibility, String summary,
                            String details, Instant createdAt) {}

    /** The immutable history, oldest first. Internal entries only for staff. */
    public List<TicketEvent> events(UUID ticketId, AppUser viewer) {
        Ticket ticket = loadVisible(ticketId, viewer);
        boolean includeInternal = TicketVisibility.canSeeInternal(viewer, ticket);
        List<EventRow> rows = jdbc.sql("""
                        SELECT id, event_type, actor_id, visibility, summary, details, created_at
                          FROM ticket_events
                         WHERE ticket_id = :ticketId""" + (includeInternal ? "" : " AND visibility = 'PUBLIC'")
                        + " ORDER BY created_at, id")
                .param("ticketId", ticketId)
                .query((rs, n) -> new EventRow(Jdbc.uuid(rs, "id"),
                        Jdbc.enumValue(rs, "event_type", TicketEventType.class), Jdbc.uuid(rs, "actor_id"),
                        Jdbc.enumValue(rs, "visibility", CommentVisibility.class), rs.getString("summary"),
                        rs.getString("details"), Jdbc.instant(rs, "created_at")))
                .list();
        Set<UUID> actorIds = new HashSet<>();
        rows.forEach(row -> {
            if (row.actorId() != null) {
                actorIds.add(row.actorId());
            }
        });
        Map<UUID, UserRef> actors = refs.users(actorIds, viewer);
        return rows.stream()
                .map(row -> new TicketEvent(row.id(), row.type(),
                        row.actorId() == null ? null : userRef(actors, row.actorId()), row.createdAt(),
                        row.visibility() == null ? CommentVisibility.PUBLIC : row.visibility(), row.summary(),
                        FlatJson.read(row.details())))
                .toList();
    }

    private static UserRef userRef(Map<UUID, UserRef> users, UUID id) {
        UserRef ref = users.get(id);
        return ref != null ? ref : new UserRef(id, "Unknown user", null);
    }
}
