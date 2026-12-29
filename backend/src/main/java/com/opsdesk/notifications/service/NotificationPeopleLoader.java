package com.opsdesk.notifications.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.notifications.plan.People;
import com.opsdesk.tickets.event.TicketAssignmentChangedEvent;
import com.opsdesk.tickets.event.TicketDomainEvent;
import com.opsdesk.tickets.event.TicketRef;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Loads the people an event can concern: who is active, and who staffs and leads the ticket's team. */
@Component
public class NotificationPeopleLoader {

    private final JdbcClient jdbc;

    public NotificationPeopleLoader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public People load(TicketDomainEvent event) {
        TicketRef ticket = event.ticket();
        Set<UUID> staff = new LinkedHashSet<>();
        Set<UUID> leads = new LinkedHashSet<>();
        Set<UUID> involved = new LinkedHashSet<>();
        add(involved, ticket.requesterId());
        add(involved, ticket.assigneeId());

        if (ticket.teamId() != null) {
            members(ticket.teamId(), staff, leads);
        }
        if (event instanceof TicketAssignmentChangedEvent change) {
            add(involved, change.previousAssigneeId());
            if (change.previousTeamId() != null && !change.previousTeamId().equals(ticket.teamId())) {
                members(change.previousTeamId(), staff, new LinkedHashSet<>()); // they only need to refresh their lists
            }
        }
        involved.addAll(staff);
        Set<UUID> active = new LinkedHashSet<>(activeAmong(involved));
        return new People(active, staff, leads);
    }

    private void members(UUID teamId, Set<UUID> staff, Set<UUID> leads) {
        jdbc.sql("""
                        SELECT m.user_id, m.team_role FROM team_memberships m JOIN users u ON u.id = m.user_id
                         WHERE m.team_id = :team AND u.status = 'ACTIVE'
                         ORDER BY m.user_id
                        """)
                .param("team", teamId)
                .query((rs, n) -> new Object[] {Jdbc.uuid(rs, "user_id"), rs.getString("team_role")})
                .list()
                .forEach(row -> {
                    staff.add((UUID) row[0]);
                    if ("LEAD".equals(row[1])) {
                        leads.add((UUID) row[0]);
                    }
                });
    }

    private List<UUID> activeAmong(Set<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT id FROM users WHERE id IN (:ids) AND status = 'ACTIVE' ORDER BY id")
                .param("ids", ids)
                .query((rs, n) -> Jdbc.uuid(rs, "id"))
                .list();
    }

    private static void add(Set<UUID> set, UUID id) {
        if (id != null) {
            set.add(id);
        }
    }
}
