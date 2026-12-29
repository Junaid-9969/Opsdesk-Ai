package com.opsdesk.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Pins the role -> permission matrix documented in docs/permission-matrix.md. */
class RoleTest {

    @Test
    void agentIncludesEverythingAnEmployeeCanDo() {
        assertTrue(Role.AGENT.permissions().containsAll(Role.EMPLOYEE.permissions()));
    }

    @Test
    void teamLeadIncludesEverythingAnAgentCanDo() {
        assertTrue(Role.TEAM_LEAD.permissions().containsAll(Role.AGENT.permissions()));
    }

    @Test
    void employeeCannotWorkOnOtherPeoplesTickets() {
        Set<Permission> employee = Role.EMPLOYEE.permissions();
        assertTrue(employee.contains(Permission.TICKET_CREATE));
        assertTrue(employee.contains(Permission.TICKET_VIEW_OWN));
        assertFalse(employee.contains(Permission.TICKET_VIEW_TEAM));
        assertFalse(employee.contains(Permission.TICKET_VIEW_ALL));
        assertFalse(employee.contains(Permission.TICKET_COMMENT_INTERNAL));
        assertFalse(employee.contains(Permission.TICKET_TRANSITION));
        assertFalse(employee.contains(Permission.KB_VIEW_STAFF));
    }

    @Test
    void agentCannotAdministerOrSeeBeyondTheirTeams() {
        Set<Permission> agent = Role.AGENT.permissions();
        for (Permission forbidden : EnumSet.of(Permission.USER_MANAGE, Permission.TEAM_MANAGE, Permission.CATEGORY_MANAGE,
                Permission.SETTINGS_MANAGE, Permission.SLA_MANAGE, Permission.AI_CONFIGURE, Permission.AUDIT_VIEW,
                Permission.ANALYTICS_ORG, Permission.TICKET_VIEW_ALL, Permission.TICKET_ASSIGN_TEAM)) {
            assertFalse(agent.contains(forbidden), "agent must not hold " + forbidden);
        }
    }

    @Test
    void teamLeadDoesNotAutomaticallyManageSlaOrSeeEveryTeam() {
        Set<Permission> lead = Role.TEAM_LEAD.permissions();
        assertFalse(lead.contains(Permission.SLA_MANAGE), "SLA_MANAGE must be granted explicitly");
        assertFalse(lead.contains(Permission.TICKET_VIEW_ALL));
        assertFalse(lead.contains(Permission.ANALYTICS_ORG));
        assertTrue(lead.contains(Permission.TICKET_ASSIGN_TEAM));
        assertTrue(lead.contains(Permission.ANALYTICS_TEAM));
    }

    @Test
    void administratorHoldsEverythingExceptAuditExport() {
        Set<Permission> expected = EnumSet.allOf(Permission.class);
        expected.remove(Permission.AUDIT_EXPORT);
        assertEquals(expected, Role.ADMIN.permissions());
    }

    @Test
    void auditorIsReadOnlyAndSeesAuditDataOnly() {
        assertEquals(EnumSet.of(Permission.AUDIT_VIEW, Permission.AUDIT_EXPORT), Role.AUDITOR.permissions());
    }

    @Test
    void everyPermissionIsGrantedByAtLeastOneRole() {
        Set<Permission> granted = Role.permissionsOf(EnumSet.allOf(Role.class));
        assertEquals(EnumSet.allOf(Permission.class), granted);
    }

    @Test
    void permissionsOfRolesIsTheUnion() {
        Set<Permission> union = Role.permissionsOf(EnumSet.of(Role.EMPLOYEE, Role.AUDITOR));
        assertTrue(union.contains(Permission.TICKET_CREATE));
        assertTrue(union.contains(Permission.AUDIT_VIEW));
        assertFalse(union.contains(Permission.TICKET_VIEW_TEAM));
    }

    @Test
    void roleAuthorityHasRolePrefix() {
        assertEquals("ROLE_TEAM_LEAD", Role.TEAM_LEAD.authority());
    }
}
