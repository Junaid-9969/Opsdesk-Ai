package com.opsdesk.tickets.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.security.AppUser;
import com.opsdesk.security.Role;
import com.opsdesk.testsupport.Users;
import com.opsdesk.tickets.domain.TicketVisibility.Scope;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Who may see which ticket, and which parts of it. The same rules back {@code canView} and the SQL {@code scope}. */
class TicketVisibilityTest {

    private final UUID teamA = UUID.randomUUID();
    private final UUID teamB = UUID.randomUUID();
    private final UUID someoneElse = UUID.randomUUID();

    private final AppUser employee = Users.of("Erin", Role.EMPLOYEE);
    private final AppUser agentA = Users.inTeam("Alice", teamA, false, Role.AGENT);
    private final AppUser leadA = Users.inTeam("Lena", teamA, true, Role.TEAM_LEAD);
    private final AppUser admin = Users.of("Ada", Role.ADMIN);
    private final AppUser auditor = Users.of("Aud", Role.AUDITOR);

    // ---- canView ---------------------------------------------------------------------------

    @Test
    void anEmployeeSeesTheirOwnTicketsOnly() {
        assertTrue(TicketVisibility.canView(employee, employee.getId(), null, teamA));
        assertFalse(TicketVisibility.canView(employee, someoneElse, null, teamA));
    }

    @Test
    void anEmployeeDoesNotSeeATicketJustBecauseItIsAssignedToThem() {
        // an employee cannot be an assignee in practice, but the rule must not depend on it
        assertFalse(TicketVisibility.canView(employee, someoneElse, employee.getId(), teamA));
    }

    @Test
    void anAgentSeesTicketsOfTheirTeamsAndTicketsAssignedToThem() {
        assertTrue(TicketVisibility.canView(agentA, someoneElse, null, teamA));
        assertTrue(TicketVisibility.canView(agentA, someoneElse, agentA.getId(), teamB));
        assertFalse(TicketVisibility.canView(agentA, someoneElse, someoneElse, teamB));
        assertFalse(TicketVisibility.canView(agentA, someoneElse, null, null));
    }

    @Test
    void anAgentSeesTicketsTheyRequestedThemselves() {
        assertTrue(TicketVisibility.canView(agentA, agentA.getId(), null, teamB));
    }

    @Test
    void aTeamLeadSeesTheirTeamButNotOtherTeams() {
        assertTrue(TicketVisibility.canView(leadA, someoneElse, null, teamA));
        assertFalse(TicketVisibility.canView(leadA, someoneElse, null, teamB));
    }

    @Test
    void anAdministratorSeesEverything() {
        assertTrue(TicketVisibility.canView(admin, someoneElse, someoneElse, teamB));
        assertTrue(TicketVisibility.canView(admin, someoneElse, null, null));
    }

    @Test
    void anAuditorSeesNoTickets() {
        assertFalse(TicketVisibility.canView(auditor, auditor.getId(), auditor.getId(), teamA));
        assertFalse(TicketVisibility.canView(auditor, someoneElse, null, teamA));
    }

    // ---- internal parts ----------------------------------------------------------------------

    @Test
    void employeesNeverSeeInternalNotes() {
        assertFalse(TicketVisibility.canSeeInternal(employee, employee.getId(), null, teamA));
        assertFalse(TicketVisibility.canSeeInternal(employee, someoneElse, employee.getId(), teamA));
    }

    @Test
    void staffWhoWorkTheTicketSeeInternalNotes() {
        assertTrue(TicketVisibility.canSeeInternal(agentA, someoneElse, null, teamA));
        assertTrue(TicketVisibility.canSeeInternal(agentA, someoneElse, agentA.getId(), teamB));
        assertTrue(TicketVisibility.canSeeInternal(admin, someoneElse, null, teamB));
    }

    @Test
    void staffOutsideTheTicketsTeamDoNotSeeInternalNotes() {
        assertFalse(TicketVisibility.canSeeInternal(agentA, someoneElse, someoneElse, teamB));
    }

    @Test
    void theRequesterNeverSeesInternalNotesEvenWhenTheyAreStaff() {
        assertFalse(TicketVisibility.canSeeInternal(agentA, agentA.getId(), agentA.getId(), teamA));
        assertFalse(TicketVisibility.canSeeInternal(admin, admin.getId(), null, teamA));
        assertTrue(TicketVisibility.canView(agentA, agentA.getId(), agentA.getId(), teamA));
    }

    @Test
    void isStaffForDistinguishesTheRoleOnThisParticularTicket() {
        assertTrue(TicketVisibility.isStaffFor(agentA, null, teamA));
        assertTrue(TicketVisibility.isStaffFor(agentA, agentA.getId(), teamB));
        assertFalse(TicketVisibility.isStaffFor(agentA, someoneElse, teamB));
        assertTrue(TicketVisibility.isStaffFor(admin, null, null));
        assertFalse(TicketVisibility.isStaffFor(employee, employee.getId(), teamA));
    }

    // ---- assigning ---------------------------------------------------------------------------

    @Test
    void onlyLeadsOfTheTeamAndAdministratorsMayAssignOthers() {
        assertTrue(TicketVisibility.canAssignOthers(leadA, teamA));
        assertFalse(TicketVisibility.canAssignOthers(leadA, teamB));
        assertFalse(TicketVisibility.canAssignOthers(leadA, null));
        assertTrue(TicketVisibility.canAssignOthers(admin, teamB));
        assertTrue(TicketVisibility.canAssignOthers(admin, null));
        assertFalse(TicketVisibility.canAssignOthers(agentA, teamA));
        assertFalse(TicketVisibility.canAssignOthers(employee, teamA));
    }

    @Test
    void aMemberWhoDoesNotLeadCannotAssignOthers() {
        AppUser member = Users.inTeam("Mo", teamA, false, Role.TEAM_LEAD); // lead *role*, but only a member of the team
        assertFalse(TicketVisibility.canAssignOthers(member, teamA));
    }

    // ---- SQL scope -----------------------------------------------------------------------------

    @Test
    void administratorsAreNotRestricted() {
        Scope scope = TicketVisibility.scope(admin, "t");
        assertEquals("TRUE", scope.sql());
        assertTrue(scope.params().isEmpty());
    }

    @Test
    void employeesAreRestrictedToTheirOwnTickets() {
        Scope scope = TicketVisibility.scope(employee, "t");
        assertEquals("(t.requester_id = :viewerId)", scope.sql());
        assertEquals(Map.of("viewerId", employee.getId()), scope.params());
    }

    @Test
    void agentsAreRestrictedToOwnAssignedAndTeamTickets() {
        Scope scope = TicketVisibility.scope(agentA, "tk");
        assertEquals("(tk.requester_id = :viewerId OR tk.assignee_id = :viewerId OR tk.team_id IN (:viewerTeamIds))",
                scope.sql());
        assertEquals(agentA.getId(), scope.params().get("viewerId"));
        assertEquals(List.of(teamA), scope.params().get("viewerTeamIds"));
    }

    @Test
    void anAgentWithoutTeamsGetsNoEmptyInList() {
        AppUser loner = Users.of("Lone", Role.AGENT);
        Scope scope = TicketVisibility.scope(loner, "t");
        assertEquals("(t.requester_id = :viewerId OR t.assignee_id = :viewerId)", scope.sql());
        assertFalse(scope.params().containsKey("viewerTeamIds"), "an empty IN () is invalid SQL");
    }

    @Test
    void aUserWhoCanSeeNothingGetsAFalseScope() {
        Scope scope = TicketVisibility.scope(auditor, "t");
        assertEquals("FALSE", scope.sql());
        assertTrue(scope.params().isEmpty());
    }

    @Test
    void theScopeOnlyUsesTheDocumentedParameterNames() {
        Scope scope = TicketVisibility.scope(leadA, "t");
        for (String name : scope.params().keySet()) {
            assertTrue(name.equals("viewerId") || name.equals("viewerTeamIds"), "unexpected parameter " + name);
        }
        assertTrue(scope.sql().contains(":viewerId"));
        assertTrue(scope.sql().contains(":viewerTeamIds"));
    }
}
