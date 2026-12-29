package com.opsdesk.admin.teams;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.admin.teams.TeamRules.Member;
import com.opsdesk.admin.teams.TeamRules.UserInfo;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TeamRulesTest {

    private static final UUID AGENT = UUID.randomUUID();
    private static final UUID LEAD = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();
    private static final UUID DISABLED = UUID.randomUUID();
    private static final UUID AUDITOR = UUID.randomUUID();

    private static final Map<UUID, UserInfo> USERS = Map.of(
            AGENT, new UserInfo("Agent", true, EnumSet.of(Role.AGENT)),
            LEAD, new UserInfo("Lead", true, EnumSet.of(Role.TEAM_LEAD)),
            ADMIN, new UserInfo("Admin", true, EnumSet.of(Role.ADMIN)),
            EMPLOYEE, new UserInfo("Employee", true, EnumSet.of(Role.EMPLOYEE)),
            DISABLED, new UserInfo("Gone", false, EnumSet.of(Role.AGENT)),
            AUDITOR, new UserInfo("Auditor", true, EnumSet.of(Role.AUDITOR)));

    // ---- deactivation -------------------------------------------------------------------------

    @Test
    void anUnusedTeamCanBeDeactivated() {
        assertDoesNotThrow(() -> TeamRules.assertCanDeactivate(0, 0));
    }

    @Test
    void aTeamThatIsTheDefaultOfActiveCategoriesCannotBeDeactivated() {
        ApiException one = assertThrows(ApiException.class, () -> TeamRules.assertCanDeactivate(1, 0));
        assertEquals(ErrorCode.BUSINESS_RULE_VIOLATION, one.code());
        assertTrue(one.getMessage().contains("1 active category"), one.getMessage());
        ApiException many = assertThrows(ApiException.class, () -> TeamRules.assertCanDeactivate(3, 0));
        assertTrue(many.getMessage().contains("3 active categories"), many.getMessage());
    }

    @Test
    void aTeamWithOpenTicketsCannotBeDeactivated() {
        ApiException one = assertThrows(ApiException.class, () -> TeamRules.assertCanDeactivate(0, 1));
        assertTrue(one.getMessage().contains("1 open ticket."), one.getMessage());
        ApiException many = assertThrows(ApiException.class, () -> TeamRules.assertCanDeactivate(0, 12));
        assertTrue(many.getMessage().contains("12 open tickets"), many.getMessage());
    }

    // ---- members ------------------------------------------------------------------------------

    @Test
    void staffCanJoinAsMembersAndTeamLeadsOrAdministratorsAsLeads() {
        assertDoesNotThrow(() -> TeamRules.validateMembers(List.of(
                new Member(AGENT, TeamRole.MEMBER), new Member(LEAD, TeamRole.LEAD),
                new Member(ADMIN, TeamRole.LEAD)), USERS, Map.of()));
        assertDoesNotThrow(() -> TeamRules.validateMembers(List.of(
                new Member(LEAD, TeamRole.MEMBER), new Member(ADMIN, TeamRole.MEMBER)), USERS, Map.of()));
        assertDoesNotThrow(() -> TeamRules.validateMembers(List.of(), USERS, Map.of()));
    }

    @Test
    void anAgentCannotLeadATeam() {
        assertRejected(List.of(new Member(AGENT, TeamRole.LEAD)), Map.of(), "Team Lead");
    }

    @Test
    void employeesAndAuditorsCannotJoin() {
        assertRejected(List.of(new Member(EMPLOYEE, TeamRole.MEMBER)), Map.of(), "no support role");
        assertRejected(List.of(new Member(AUDITOR, TeamRole.MEMBER)), Map.of(), "no support role");
    }

    @Test
    void aDisabledAccountCannotJoin() {
        assertRejected(List.of(new Member(DISABLED, TeamRole.MEMBER)), Map.of(), "disabled");
    }

    @Test
    void existingMembersAreNotCheckedAgainSoUnrelatedChangesNeverFail() {
        Map<UUID, TeamRole> current = new LinkedHashMap<>();
        current.put(DISABLED, TeamRole.MEMBER);   // left the company, still listed
        current.put(EMPLOYEE, TeamRole.MEMBER);   // lost the agent role
        assertDoesNotThrow(() -> TeamRules.validateMembers(List.of(
                new Member(DISABLED, TeamRole.MEMBER), new Member(EMPLOYEE, TeamRole.MEMBER),
                new Member(AGENT, TeamRole.MEMBER)), USERS, current));
    }

    @Test
    void anExistingLeadWhoLostTheRoleKeepsTheirPlaceButNobodyElseCanBeMadeLeadWithoutIt() {
        Map<UUID, TeamRole> current = Map.of(AGENT, TeamRole.LEAD); // was a lead, is only an agent now
        assertDoesNotThrow(() -> TeamRules.validateMembers(List.of(new Member(AGENT, TeamRole.LEAD)), USERS, current));
        // an existing plain member cannot be promoted without the role
        assertRejected(List.of(new Member(AGENT, TeamRole.LEAD)), Map.of(AGENT, TeamRole.MEMBER), "Team Lead");
    }

    @Test
    void duplicatesUnknownPeopleAndNullEntriesAreRejected() {
        assertRejected(List.of(new Member(AGENT, TeamRole.MEMBER), new Member(AGENT, TeamRole.LEAD)), Map.of(),
                "more than once");
        assertRejected(List.of(new Member(UUID.randomUUID(), TeamRole.MEMBER)), Map.of(), "Unknown person");
        assertRejected(List.of(new Member(null, TeamRole.MEMBER)), Map.of(), "needs a person");
        assertRejected(List.of(new Member(AGENT, null)), Map.of(), "needs a person");
        ApiException missing = assertThrows(ApiException.class, () -> TeamRules.validateMembers(null, USERS, Map.of()));
        assertEquals("members", missing.fieldErrors().get(0).field());
    }

    @Test
    void aTeamHasAtMostTwoHundredMembers() {
        Map<UUID, UserInfo> many = new LinkedHashMap<>();
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < TeamRules.MAX_MEMBERS + 1; i++) {
            UUID id = UUID.randomUUID();
            many.put(id, new UserInfo("P" + i, true, EnumSet.of(Role.AGENT)));
            members.add(new Member(id, TeamRole.MEMBER));
        }
        assertRejected(members, Map.of(), "at most");
        assertDoesNotThrow(() -> TeamRules.validateMembers(members.subList(0, TeamRules.MAX_MEMBERS), many, Map.of()));
    }

    // ---- removal ------------------------------------------------------------------------------

    @Test
    void peopleWithoutOpenTicketsCanLeave() {
        assertDoesNotThrow(() -> TeamRules.assertCanRemove(Map.of()));
    }

    @Test
    void peopleWithOpenTicketsCannotLeaveAndAreNamed() {
        Map<String, Long> holders = new LinkedHashMap<>();
        holders.put("Alice", 3L);
        holders.put("Bob", 1L);
        ApiException error = assertThrows(ApiException.class, () -> TeamRules.assertCanRemove(holders));
        assertEquals(ErrorCode.BUSINESS_RULE_VIOLATION, error.code());
        assertTrue(error.getMessage().contains("Alice (3), Bob (1)"), error.getMessage());
    }

    private static void assertRejected(List<Member> members, Map<UUID, TeamRole> current, String messagePart) {
        ApiException error = assertThrows(ApiException.class, () -> TeamRules.validateMembers(members, USERS, current));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("members", error.fieldErrors().get(0).field());
        assertTrue(error.fieldErrors().get(0).message().contains(messagePart), error.fieldErrors().get(0).message());
    }
}
