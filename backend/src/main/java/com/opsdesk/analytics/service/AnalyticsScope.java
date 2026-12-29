package com.opsdesk.analytics.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Which tickets a dashboard is about. Every metric query is written once, against the alias {@code t} of the tickets
 * table, and narrowed by one of these conditions, so what a role may count is decided in exactly one place:
 * employees count their own requests, agents the tickets assigned to them and the queues of their teams, team leads
 * the teams they lead, administrators the whole organisation or any single team.
 */
public final class AnalyticsScope {

    /** A SQL condition on {@code tickets t} and its named parameters. */
    public record Scope(String sql, Map<String, Object> params) {}

    private AnalyticsScope() {}

    public static Scope requestedBy(UUID userId) {
        return new Scope("t.requester_id = :scopeUser", Map.of("scopeUser", userId));
    }

    public static Scope assignedTo(UUID userId) {
        return new Scope("t.assignee_id = :scopeUser", Map.of("scopeUser", userId));
    }

    /** Assigned to the agent, or in the queue of one of the agent's teams. */
    public static Scope agent(AppUser agent) {
        Set<UUID> teams = agent.getMemberTeamIds();
        if (teams.isEmpty()) {
            return assignedTo(agent.getId());
        }
        return new Scope("(t.assignee_id = :scopeUser OR t.team_id IN (:scopeTeams))",
                Map.of("scopeUser", agent.getId(), "scopeTeams", teams));
    }

    public static Scope team(UUID teamId) {
        return new Scope("t.team_id = :scopeTeam", Map.of("scopeTeam", teamId));
    }

    public static Scope organisation() {
        return new Scope("TRUE", Map.of());
    }

    /**
     * The team a team-analytics request is about; null means the whole organisation.
     *
     * <ul>
     *   <li>ANALYTICS_ORG: any existing team, or the organisation when no team is given.
     *   <li>ANALYTICS_TEAM: a team the caller leads; when no team is given and the caller leads exactly one, that one.
     * </ul>
     * An unknown team is 404; a team that exists but may not be analysed by the caller is 403.
     */
    public static UUID resolveTeam(AppUser viewer, UUID requested, Predicate<UUID> teamExists) {
        if (!viewer.has(Permission.ANALYTICS_ORG) && !viewer.has(Permission.ANALYTICS_TEAM)) {
            throw ApiException.forbidden("You may not view team analytics.");
        }
        if (requested != null && !teamExists.test(requested)) {
            throw ApiException.notFound("Team");
        }
        if (viewer.has(Permission.ANALYTICS_ORG)) {
            return requested;
        }
        Set<UUID> led = viewer.getLedTeamIds();
        if (led.isEmpty()) {
            throw ApiException.forbidden("You do not lead a team.");
        }
        if (requested == null) {
            if (led.size() == 1) {
                return led.iterator().next();
            }
            throw ApiException.validation("teamId", "Choose one of the teams you lead.");
        }
        if (!led.contains(requested)) {
            throw ApiException.forbidden("You can only view analytics of teams you lead.");
        }
        return requested;
    }
}
