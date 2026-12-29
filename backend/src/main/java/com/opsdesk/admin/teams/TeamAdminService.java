package com.opsdesk.admin.teams;

import com.opsdesk.admin.teams.dto.TeamDto;
import com.opsdesk.admin.teams.dto.TeamMemberDto;
import com.opsdesk.admin.teams.dto.TeamMembersUpdateRequest;
import com.opsdesk.admin.teams.dto.TeamUpsertRequest;
import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.common.util.Texts;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.teams.Team;
import com.opsdesk.teams.TeamRepository;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.tickets.domain.TicketSql;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Teams and their members. People with TEAM_MANAGE see and change everything; staff see the teams they belong to. */
@Service
public class TeamAdminService {

    private final TeamRepository teams;
    private final JdbcClient jdbc;
    private final RefLookup refs;
    private final AuditService audit;
    private final Clock clock;

    public TeamAdminService(TeamRepository teams, JdbcClient jdbc, RefLookup refs, AuditService audit, Clock clock) {
        this.teams = teams;
        this.jdbc = jdbc;
        this.refs = refs;
        this.audit = audit;
        this.clock = clock;
    }

    // ---- read ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<TeamDto> list(AppUser viewer) {
        List<Team> visible = viewer.has(Permission.TEAM_MANAGE)
                ? teams.findAll().stream().sorted(java.util.Comparator.comparing(t -> t.getName().toLowerCase())).toList()
                : teams.findAllById(viewer.getMemberTeamIds()).stream()
                        .filter(Team::isActive)
                        .sorted(java.util.Comparator.comparing(t -> t.getName().toLowerCase()))
                        .toList();
        return toDtos(visible, viewer);
    }

    /** Active teams as plain references, for assignment pickers. */
    @Transactional(readOnly = true)
    public List<TeamRef> directory() {
        return teams.findAllByActiveTrueOrderByNameAsc().stream().map(t -> new TeamRef(t.getId(), t.getName())).toList();
    }

    @Transactional(readOnly = true)
    public List<TeamMemberDto> members(UUID teamId, AppUser viewer) {
        Team team = teams.findById(teamId).orElseThrow(() -> ApiException.notFound("Team"));
        if (!viewer.has(Permission.TEAM_MANAGE) && !viewer.isMemberOf(team.getId())) {
            throw ApiException.notFound("Team");
        }
        return loadMembers(team.getId(), viewer);
    }

    private List<TeamMemberDto> loadMembers(UUID teamId, AppUser viewer) {
        boolean withEmail = viewer.canSeeEmails();
        Map<UUID, Long> open = openTicketsByAssignee(teamId);
        return jdbc.sql("""
                        SELECT m.user_id, u.display_name, u.email, m.team_role
                          FROM team_memberships m JOIN users u ON u.id = m.user_id
                         WHERE m.team_id = :teamId
                         ORDER BY CASE m.team_role WHEN 'LEAD' THEN 0 ELSE 1 END, lower(u.display_name), u.id
                        """)
                .param("teamId", teamId)
                .query((rs, n) -> {
                    UUID userId = Jdbc.uuid(rs, "user_id");
                    return new TeamMemberDto(userId, rs.getString("display_name"),
                            withEmail ? rs.getString("email") : null, TeamRole.valueOf(rs.getString("team_role")),
                            open.getOrDefault(userId, 0L));
                })
                .list();
    }

    private Map<UUID, Long> openTicketsByAssignee(UUID teamId) {
        Map<UUID, Long> counts = new HashMap<>();
        jdbc.sql("SELECT t.assignee_id, count(*) AS n FROM tickets t WHERE t.team_id = :teamId AND t.assignee_id IS NOT NULL AND "
                        + TicketSql.IS_OPEN + " GROUP BY t.assignee_id")
                .param("teamId", teamId)
                .query((rs, n) -> Map.entry(Jdbc.uuid(rs, "assignee_id"), rs.getLong("n")))
                .list()
                .forEach(entry -> counts.put(entry.getKey(), entry.getValue()));
        return counts;
    }

    private List<TeamDto> toDtos(Collection<Team> list, AppUser viewer) {
        if (list.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = list.stream().map(Team::getId).toList();
        Map<UUID, Integer> counts = new HashMap<>();
        Map<UUID, List<UUID>> leadIds = new HashMap<>();
        record Row(UUID teamId, UUID userId, TeamRole role) {}
        jdbc.sql("SELECT team_id, user_id, team_role FROM team_memberships WHERE team_id IN (:ids)")
                .param("ids", ids)
                .query((rs, n) -> new Row(Jdbc.uuid(rs, "team_id"), Jdbc.uuid(rs, "user_id"),
                        TeamRole.valueOf(rs.getString("team_role"))))
                .list()
                .forEach(row -> {
                    counts.merge(row.teamId(), 1, Integer::sum);
                    if (row.role() == TeamRole.LEAD) {
                        leadIds.computeIfAbsent(row.teamId(), k -> new ArrayList<>()).add(row.userId());
                    }
                });
        Map<UUID, UserRef> leadRefs = refs.users(leadIds.values().stream().flatMap(List::stream).toList(), viewer);
        return list.stream()
                .map(team -> new TeamDto(team.getId(), team.getName(), team.getDescription(), team.isActive(),
                        counts.getOrDefault(team.getId(), 0),
                        leadIds.getOrDefault(team.getId(), List.of()).stream()
                                .map(leadRefs::get)
                                .filter(java.util.Objects::nonNull)
                                .sorted(java.util.Comparator.comparing(ref -> ref.displayName().toLowerCase()))
                                .toList()))
                .toList();
    }

    // ---- create / update ----------------------------------------------------------------------

    @Transactional
    public TeamDto create(AppUser actor, TeamUpsertRequest request) {
        String name = name(request.name());
        String description = description(request.description());
        if (teams.existsByNameIgnoreCase(name)) {
            throw ApiException.validation("name", "A team with this name already exists.");
        }
        boolean active = request.active() == null || request.active();
        Team team = Team.create(UUID.randomUUID(), name, description, active, clock.instant());
        saveUnique(team);
        audit.record(AuditAction.TEAM_CREATED, AuditEntityType.TEAM, team.getId(), "Team '" + name + "' created",
                Map.of("name", name));
        return toDtos(List.of(team), actor).get(0);
    }

    @Transactional
    public TeamDto update(AppUser actor, UUID id, TeamUpsertRequest request) {
        Team team = teams.findById(id).orElseThrow(() -> ApiException.notFound("Team"));
        String name = name(request.name());
        String description = description(request.description());
        teams.findByNameIgnoreCase(name).filter(other -> !other.getId().equals(id)).ifPresent(other -> {
            throw ApiException.validation("name", "A team with this name already exists.");
        });
        boolean active = request.active() == null ? team.isActive() : request.active();
        if (team.isActive() && !active) {
            TeamRules.assertCanDeactivate(activeCategoriesUsing(id), openTickets(id));
        }
        String oldName = team.getName();
        String oldDescription = team.getDescription();
        boolean oldActive = team.isActive();
        team.update(name, description, active, clock.instant());
        saveUnique(team);

        Map<String, String> details = new LinkedHashMap<>();
        if (!oldName.equals(name)) {
            details.put("name", oldName + " -> " + name);
        }
        if (!java.util.Objects.equals(oldDescription, description)) {
            details.put("description", "changed");
        }
        if (oldActive != active) {
            details.put("active", oldActive + " -> " + active);
        }
        if (!details.isEmpty()) {
            audit.record(AuditAction.TEAM_UPDATED, AuditEntityType.TEAM, id, "Team '" + name + "' updated", details);
        }
        return toDtos(List.of(team), actor).get(0);
    }

    private void saveUnique(Team team) {
        try {
            teams.saveAndFlush(team);
        } catch (DataIntegrityViolationException ex) {
            // two administrators creating the same name at the same moment: the unique index decides
            throw ApiException.validation("name", "A team with this name already exists.");
        }
    }

    // ---- members ------------------------------------------------------------------------------

    @Transactional
    public List<TeamMemberDto> replaceMembers(AppUser actor, UUID teamId, TeamMembersUpdateRequest request) {
        Team team = teams.findById(teamId).orElseThrow(() -> ApiException.notFound("Team"));
        List<TeamRules.Member> requested = request.members().stream()
                .map(entry -> new TeamRules.Member(entry.userId(), entry.teamRole()))
                .toList();

        Map<UUID, TeamRole> current = currentMembers(teamId);
        Set<UUID> requestedIds = requested.stream().map(TeamRules.Member::userId).collect(Collectors.toSet());
        Map<UUID, TeamRules.UserInfo> infos = userInfos(requestedIds);
        TeamRules.validateMembers(requested, infos, current);

        List<UUID> removed = current.keySet().stream().filter(id -> !requestedIds.contains(id)).toList();
        if (!removed.isEmpty()) {
            Map<UUID, Long> open = openTicketsByAssignee(teamId);
            Map<String, Long> holders = new LinkedHashMap<>();
            Map<UUID, String> names = displayNames(removed);
            for (UUID id : removed) {
                long count = open.getOrDefault(id, 0L);
                if (count > 0) {
                    holders.put(names.getOrDefault(id, id.toString()), count);
                }
            }
            TeamRules.assertCanRemove(holders);
            jdbc.sql("DELETE FROM team_memberships WHERE team_id = :teamId AND user_id IN (:ids)")
                    .param("teamId", teamId)
                    .param("ids", removed)
                    .update();
        }

        Instant now = clock.instant();
        int added = 0;
        int roleChanges = 0;
        for (TeamRules.Member member : requested) {
            TeamRole before = current.get(member.userId());
            if (before == member.role()) {
                continue;
            }
            jdbc.sql("""
                            INSERT INTO team_memberships (team_id, user_id, team_role, joined_at)
                            VALUES (:teamId, :userId, :role, :now)
                            ON CONFLICT (team_id, user_id) DO UPDATE SET team_role = EXCLUDED.team_role
                            """)
                    .param("teamId", teamId)
                    .param("userId", member.userId())
                    .param("role", member.role().name())
                    .param("now", Jdbc.ts(now))
                    .update();
            if (before == null) {
                added++;
            } else {
                roleChanges++;
            }
        }
        if (added + roleChanges + removed.size() > 0) {
            Map<String, String> details = new LinkedHashMap<>();
            details.put("added", String.valueOf(added));
            details.put("removed", String.valueOf(removed.size()));
            details.put("roleChanged", String.valueOf(roleChanges));
            details.put("members", String.valueOf(requested.size()));
            audit.record(AuditAction.TEAM_MEMBERS_CHANGED, AuditEntityType.TEAM, teamId,
                    "Members of team '" + team.getName() + "' changed", details);
        }
        return loadMembers(teamId, actor);
    }

    private Map<UUID, TeamRole> currentMembers(UUID teamId) {
        Map<UUID, TeamRole> result = new HashMap<>();
        jdbc.sql("SELECT user_id, team_role FROM team_memberships WHERE team_id = :teamId")
                .param("teamId", teamId)
                .query((rs, n) -> Map.entry(Jdbc.uuid(rs, "user_id"), TeamRole.valueOf(rs.getString("team_role"))))
                .list()
                .forEach(entry -> result.put(entry.getKey(), entry.getValue()));
        return result;
    }

    private Map<UUID, TeamRules.UserInfo> userInfos(Collection<UUID> ids) {
        Map<UUID, TeamRules.UserInfo> result = new HashMap<>();
        if (ids.isEmpty()) {
            return result;
        }
        record Row(UUID id, String name, boolean active, String role) {}
        List<Row> rows = jdbc.sql("""
                        SELECT u.id, u.display_name, (u.status = 'ACTIVE') AS active, r.role
                          FROM users u LEFT JOIN user_roles r ON r.user_id = u.id
                         WHERE u.id IN (:ids)
                        """)
                .param("ids", ids)
                .query((rs, n) -> new Row(Jdbc.uuid(rs, "id"), rs.getString("display_name"), rs.getBoolean("active"),
                        rs.getString("role")))
                .list();
        Map<UUID, Set<Role>> roles = new HashMap<>();
        for (Row row : rows) {
            Set<Role> set = roles.computeIfAbsent(row.id(), k -> EnumSet.noneOf(Role.class));
            if (row.role() != null) {
                set.add(Role.valueOf(row.role()));
            }
        }
        for (Row row : rows) {
            result.putIfAbsent(row.id(), new TeamRules.UserInfo(row.name(), row.active(), roles.get(row.id())));
        }
        return result;
    }

    private Map<UUID, String> displayNames(Collection<UUID> ids) {
        Map<UUID, String> names = new HashMap<>();
        jdbc.sql("SELECT id, display_name FROM users WHERE id IN (:ids)")
                .param("ids", ids)
                .query((rs, n) -> Map.entry(Jdbc.uuid(rs, "id"), rs.getString("display_name")))
                .list()
                .forEach(entry -> names.put(entry.getKey(), entry.getValue()));
        return names;
    }

    // ---- helpers ------------------------------------------------------------------------------

    private long activeCategoriesUsing(UUID teamId) {
        return jdbc.sql("SELECT count(*) FROM ticket_categories WHERE default_team_id = :teamId AND active")
                .param("teamId", teamId)
                .query(Long.class)
                .single();
    }

    private long openTickets(UUID teamId) {
        return jdbc.sql("SELECT count(*) FROM tickets t WHERE t.team_id = :teamId AND " + TicketSql.IS_OPEN)
                .param("teamId", teamId)
                .query(Long.class)
                .single();
    }

    private static String name(String raw) {
        String name = Texts.cleanSingleLine(raw);
        if (name == null || name.length() < 2 || name.length() > 80) {
            throw ApiException.validation("name", "The name must be between 2 and 80 characters.");
        }
        return name;
    }

    private static String description(String raw) {
        String text = Texts.cleanSingleLine(raw);
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (text.length() > 500) {
            throw ApiException.validation("description", "The description can have at most 500 characters.");
        }
        return text;
    }
}
