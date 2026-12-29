package com.opsdesk.tickets.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.sla.api.SlaState;
import com.opsdesk.tickets.api.TicketSummaryDto;
import com.opsdesk.tickets.api.TicketSummaryProvider;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketSql;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import com.opsdesk.tickets.domain.TicketVisibility;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assembles {@link TicketSummaryDto}s for a list of ticket ids, applying the visibility rules of
 * {@link TicketVisibility}. The ticket list and the dashboards both use it, so a ticket looks the same wherever it is
 * shown. It reads with plain SQL only (no JPA), in a fixed number of queries however many tickets are asked for.
 */
@Service
@Transactional(readOnly = true)
public class TicketSummaryService implements TicketSummaryProvider {

    private final JdbcClient jdbc;
    private final RefLookup refs;

    public TicketSummaryService(JdbcClient jdbc, RefLookup refs) {
        this.jdbc = jdbc;
        this.refs = refs;
    }

    private record SummaryRow(UUID id, String number, String title, TicketType type, TicketStatus status,
                              Priority priority, UUID categoryId, UUID teamId, UUID requesterId, UUID assigneeId,
                              SlaState slaState, Instant dueAt, Instant createdAt, Instant updatedAt) {}

    /** The summaries of the visible tickets among {@code idsInOrder}, in that order. Others are left out silently. */
    @Override
    public List<TicketSummaryDto> byIds(Collection<UUID> idsInOrder, AppUser viewer) {
        if (Jdbc.isEmpty(idsInOrder)) {
            return List.of();
        }
        List<UUID> ids = idsInOrder.stream().distinct().toList();
        TicketVisibility.Scope visible = TicketVisibility.scope(viewer, "t");
        Map<String, Object> params = new HashMap<>(visible.params());
        params.put("ids", ids);
        List<SummaryRow> rows = jdbc.sql("""
                        SELECT t.id, t.ticket_number, t.title, t.ticket_type, t.status, t.priority, t.category_id,
                               t.team_id, t.requester_id, t.assignee_id, t.created_at, t.updated_at,
                               (""" + TicketSql.SLA_STATE + """
                        ) AS sla_state, s.res_due_at
                          FROM tickets t
                          LEFT JOIN ticket_sla s ON s.ticket_id = t.id
                         WHERE t.id IN (:ids) AND """ + " " + visible.sql())
                .params(params)
                .query((rs, n) -> new SummaryRow(
                        Jdbc.uuid(rs, "id"), rs.getString("ticket_number"), rs.getString("title"),
                        Jdbc.enumValue(rs, "ticket_type", TicketType.class),
                        Jdbc.enumValue(rs, "status", TicketStatus.class),
                        Jdbc.enumValue(rs, "priority", Priority.class),
                        Jdbc.uuid(rs, "category_id"), Jdbc.uuid(rs, "team_id"), Jdbc.uuid(rs, "requester_id"),
                        Jdbc.uuid(rs, "assignee_id"), Jdbc.enumValue(rs, "sla_state", SlaState.class),
                        Jdbc.instant(rs, "res_due_at"), Jdbc.instant(rs, "created_at"), Jdbc.instant(rs, "updated_at")))
                .list();
        if (rows.isEmpty()) {
            return List.of();
        }

        Set<UUID> userIds = new HashSet<>();
        Set<UUID> teamIds = new HashSet<>();
        Set<UUID> categoryIds = new HashSet<>();
        for (SummaryRow row : rows) {
            userIds.add(row.requesterId());
            if (row.assigneeId() != null) {
                userIds.add(row.assigneeId());
            }
            if (row.teamId() != null) {
                teamIds.add(row.teamId());
            }
            if (row.categoryId() != null) {
                categoryIds.add(row.categoryId());
            }
        }
        Map<UUID, UserRef> users = refs.users(userIds, viewer);
        Map<UUID, TeamRef> teams = refs.teams(teamIds);
        Map<UUID, CategoryRef> categories = refs.categories(categoryIds);
        boolean seesSla = viewer.has(Permission.SLA_VIEW);

        Map<UUID, TicketSummaryDto> byId = new HashMap<>();
        for (SummaryRow row : rows) {
            byId.put(row.id(), new TicketSummaryDto(row.id(), row.number(), row.title(), row.type(), row.status(),
                    row.priority(), categories.get(row.categoryId()), teams.get(row.teamId()),
                    userRef(users, row.requesterId()), row.assigneeId() == null ? null : userRef(users, row.assigneeId()),
                    seesSla ? row.slaState() : SlaState.NONE, seesSla ? row.dueAt() : null, row.createdAt(),
                    row.updatedAt()));
        }
        return ids.stream().map(byId::get).filter(Objects::nonNull).toList();
    }

    private static UserRef userRef(Map<UUID, UserRef> users, UUID id) {
        UserRef ref = users.get(id);
        return ref != null ? ref : new UserRef(id, "Unknown user", null);
    }
}
