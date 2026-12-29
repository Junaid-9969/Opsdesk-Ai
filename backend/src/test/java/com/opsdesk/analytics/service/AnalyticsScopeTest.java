package com.opsdesk.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AnalyticsScopeTest {

    private static final UUID TEAM_A = UUID.randomUUID();
    private static final UUID TEAM_B = UUID.randomUUID();
    private static final UUID TEAM_C = UUID.randomUUID();

    private static AppUser user(List<Role> roles, List<UUID> member, List<UUID> led) {
        return new AppUser(UUID.randomUUID(), "x@example.test", "X", "hash", true, false, roles, List.of(), member, led);
    }

    private static AppUser lead(UUID... led) {
        return user(List.of(Role.TEAM_LEAD), List.of(led), List.of(led));
    }

    private static AppUser admin() {
        return user(List.of(Role.ADMIN), List.of(), List.of());
    }

    @Test
    void employeeScopeIsTheirOwnRequestsOnly() {
        UUID me = UUID.randomUUID();
        AnalyticsScope.Scope scope = AnalyticsScope.requestedBy(me);
        assertEquals("t.requester_id = :scopeUser", scope.sql());
        assertEquals(me, scope.params().get("scopeUser"));
    }

    @Test
    void agentWithTeamsSeesOwnAssignmentsAndTeamQueues() {
        AppUser agent = user(List.of(Role.AGENT), List.of(TEAM_A, TEAM_B), List.of());
        AnalyticsScope.Scope scope = AnalyticsScope.agent(agent);
        assertTrue(scope.sql().contains("t.assignee_id = :scopeUser"));
        assertTrue(scope.sql().contains("t.team_id IN (:scopeTeams)"));
        assertEquals(agent.getId(), scope.params().get("scopeUser"));
        assertEquals(Set.of(TEAM_A, TEAM_B), Set.copyOf((java.util.Collection<?>) scope.params().get("scopeTeams")));
    }

    @Test
    void agentWithoutTeamsNeverProducesAnEmptyInList() {
        AppUser agent = user(List.of(Role.AGENT), List.of(), List.of());
        AnalyticsScope.Scope scope = AnalyticsScope.agent(agent);
        assertFalse(scope.sql().contains("IN ("), scope.sql());
        assertEquals(1, scope.params().size());
    }

    @Test
    void organisationScopeHasNoParameters() {
        assertTrue(AnalyticsScope.organisation().params().isEmpty());
    }

    @Test
    void leadWithOneTeamDefaultsToIt() {
        assertEquals(TEAM_A, AnalyticsScope.resolveTeam(lead(TEAM_A), null, id -> true));
    }

    @Test
    void leadWithSeveralTeamsMustChoose() {
        ApiException e = assertThrows(ApiException.class, () -> AnalyticsScope.resolveTeam(lead(TEAM_A, TEAM_B), null, id -> true));
        assertEquals(ErrorCode.VALIDATION_FAILED, e.code());
    }

    @Test
    void leadMayAnalyseALedTeamAndNoOther() {
        AppUser lead = lead(TEAM_A, TEAM_B);
        assertEquals(TEAM_B, AnalyticsScope.resolveTeam(lead, TEAM_B, id -> true));
        ApiException e = assertThrows(ApiException.class, () -> AnalyticsScope.resolveTeam(lead, TEAM_C, id -> true));
        assertEquals(ErrorCode.ACCESS_DENIED, e.code());
    }

    @Test
    void unknownTeamIsNotFoundBeforeAnyPermissionVerdict() {
        ApiException forLead = assertThrows(ApiException.class, () -> AnalyticsScope.resolveTeam(lead(TEAM_A), TEAM_C, id -> false));
        assertEquals(ErrorCode.NOT_FOUND, forLead.code());
        ApiException forAdmin = assertThrows(ApiException.class, () -> AnalyticsScope.resolveTeam(admin(), TEAM_C, id -> false));
        assertEquals(ErrorCode.NOT_FOUND, forAdmin.code());
    }

    @Test
    void leadWithoutAnyLedTeamIsRefused() {
        AppUser notReallyLeading = user(List.of(Role.TEAM_LEAD), List.of(TEAM_A), List.of());
        ApiException e = assertThrows(ApiException.class, () -> AnalyticsScope.resolveTeam(notReallyLeading, null, id -> true));
        assertEquals(ErrorCode.ACCESS_DENIED, e.code());
    }

    @Test
    void adminMayAnalyseAnyTeamOrTheWholeOrganisation() {
        assertEquals(TEAM_C, AnalyticsScope.resolveTeam(admin(), TEAM_C, id -> true));
        assertEquals(null, AnalyticsScope.resolveTeam(admin(), null, id -> true));
    }

    @Test
    void roleWithoutAnalyticsPermissionIsRefused() {
        for (Role role : new Role[] {Role.EMPLOYEE, Role.AGENT, Role.AUDITOR}) {
            AppUser user = user(List.of(role), List.of(TEAM_A), List.of());
            assertFalse(user.has(Permission.ANALYTICS_TEAM) || user.has(Permission.ANALYTICS_ORG), role.name());
            ApiException e = assertThrows(ApiException.class, () -> AnalyticsScope.resolveTeam(user, TEAM_A, id -> true), role.name());
            assertEquals(ErrorCode.ACCESS_DENIED, e.code(), role.name());
        }
    }
}
