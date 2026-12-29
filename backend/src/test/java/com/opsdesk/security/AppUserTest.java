package com.opsdesk.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.testsupport.Users;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

class AppUserTest {

    private final UUID team = UUID.randomUUID();

    @Test
    void permissionsAreTheUnionOfAllRolesPlusExtras() {
        AppUser user = Users.withExtra("Lena", Permission.SLA_MANAGE, Role.TEAM_LEAD, Role.AUDITOR);
        assertTrue(user.has(Permission.TICKET_ASSIGN_TEAM));
        assertTrue(user.has(Permission.AUDIT_EXPORT));
        assertTrue(user.has(Permission.SLA_MANAGE));
        assertFalse(user.has(Permission.USER_MANAGE));
        assertTrue(user.hasAny(Permission.USER_MANAGE, Permission.SLA_MANAGE));
        assertFalse(user.hasAny(Permission.USER_MANAGE, Permission.AI_CONFIGURE));
    }

    @Test
    void authoritiesCarryRolesAndPermissions() {
        AppUser user = Users.withExtra("Lena", Permission.SLA_MANAGE, Role.TEAM_LEAD);
        Set<String> authorities = user.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        assertTrue(authorities.contains("ROLE_TEAM_LEAD"));
        assertTrue(authorities.contains("SLA_MANAGE"));
        assertTrue(authorities.contains("TICKET_ASSIGN_TEAM"));
        assertFalse(authorities.contains("ROLE_ADMIN"));
    }

    @Test
    void aUserWithoutRolesCanDoNothing() {
        AppUser user = new AppUser(UUID.randomUUID(), "x@example.com", "X", null, true, false,
                List.of(), List.of(), List.of(), List.of());
        assertTrue(user.getPermissions().isEmpty());
        assertTrue(user.getAuthorities().isEmpty());
        assertFalse(user.isStaff());
    }

    @Test
    void leadingATeamImpliesMembership() {
        AppUser lead = Users.inTeam("Lena", team, true, Role.TEAM_LEAD);
        assertTrue(lead.leads(team));
        assertTrue(lead.isMemberOf(team));
        assertEquals(Set.of(team), lead.getMemberTeamIds());
        assertEquals(Set.of(team), lead.getLedTeamIds());
    }

    @Test
    void aMemberDoesNotLead() {
        AppUser member = Users.inTeam("Alice", team, false, Role.AGENT);
        assertTrue(member.isMemberOf(team));
        assertFalse(member.leads(team));
        assertTrue(member.getLedTeamIds().isEmpty());
    }

    @Test
    void unknownOrMissingTeamsNeverMatch() {
        AppUser lead = Users.inTeam("Lena", team, true, Role.TEAM_LEAD);
        assertFalse(lead.isMemberOf(UUID.randomUUID()));
        assertFalse(lead.isMemberOf(null));
        assertFalse(lead.leads(null));
    }

    @Test
    void staffAreThoseWhoWorkOnOtherPeoplesTickets() {
        assertFalse(Users.of("E", Role.EMPLOYEE).isStaff());
        assertTrue(Users.of("A", Role.AGENT).isStaff());
        assertTrue(Users.of("L", Role.TEAM_LEAD).isStaff());
        assertTrue(Users.of("D", Role.ADMIN).isStaff());
        assertFalse(Users.of("U", Role.AUDITOR).isStaff());
    }

    @Test
    void emailAddressesOfOthersAreVisibleToStaffAndUserAdministratorsOnly() {
        assertFalse(Users.of("E", Role.EMPLOYEE).canSeeEmails());
        assertTrue(Users.of("A", Role.AGENT).canSeeEmails());
        assertTrue(Users.of("D", Role.ADMIN).canSeeEmails());
        assertFalse(Users.of("U", Role.AUDITOR).canSeeEmails());
        assertTrue(Users.withExtra("E", Permission.USER_MANAGE, Role.EMPLOYEE).canSeeEmails());
    }

    @Test
    void theUsernameIsTheIdAndNotTheEmailAddress() {
        UUID id = UUID.randomUUID();
        AppUser user = Users.withId(id, "Jane", Role.EMPLOYEE);
        assertEquals(id.toString(), user.getUsername());
        assertFalse(user.toString().contains("example.com"));
        assertFalse(user.toString().contains("Jane"));
    }

    @Test
    void credentialsCanBeErased() {
        AppUser user = new AppUser(UUID.randomUUID(), "x@example.com", "X", "{bcrypt}hash", true, false,
                List.of(Role.EMPLOYEE), List.of(), List.of(), List.of());
        assertEquals("{bcrypt}hash", user.getPassword());
        user.eraseCredentials();
        assertNull(user.getPassword());
    }

    @Test
    void accountFlagsAreReported() {
        AppUser disabled = new AppUser(UUID.randomUUID(), "x@example.com", "X", null, false, true,
                List.of(Role.EMPLOYEE), List.of(), List.of(), List.of());
        assertFalse(disabled.isEnabled());
        assertTrue(disabled.isMustChangePassword());
        assertTrue(disabled.isAccountNonLocked());
        assertTrue(disabled.isAccountNonExpired());
        assertTrue(disabled.isCredentialsNonExpired());
    }

    @Test
    void exposedCollectionsCannotBeChanged() {
        AppUser user = Users.inTeam("Alice", team, false, Role.AGENT);
        assertThrows(UnsupportedOperationException.class, () -> user.getRoles().add(Role.ADMIN));
        assertThrows(UnsupportedOperationException.class, () -> user.getPermissions().add(Permission.USER_MANAGE));
        assertThrows(UnsupportedOperationException.class, () -> user.getMemberTeamIds().add(UUID.randomUUID()));
        assertThrows(UnsupportedOperationException.class, () -> user.getAuthorities().clear());
    }

    @Test
    void identityIsTheId() {
        UUID id = UUID.randomUUID();
        AppUser a = Users.withId(id, "Same", Role.EMPLOYEE);
        AppUser b = Users.withId(id, "Renamed", Role.ADMIN);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, Users.withId(UUID.randomUUID(), "Same", Role.EMPLOYEE));
    }
}
