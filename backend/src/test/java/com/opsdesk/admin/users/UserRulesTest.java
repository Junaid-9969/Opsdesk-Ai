package com.opsdesk.admin.users;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.users.UserStatus;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UserRulesTest {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    // ---- roles --------------------------------------------------------------------------------

    @Test
    void atLeastOneRoleIsRequired() {
        assertRolesRejected(null);
        assertRolesRejected(List.of());
        assertRolesRejected(Arrays.asList((Role) null));
    }

    @Test
    void rolesAreDeduplicated() {
        assertEquals(EnumSet.of(Role.AGENT, Role.TEAM_LEAD),
                UserRules.validateRoles(List.of(Role.AGENT, Role.TEAM_LEAD, Role.AGENT)));
    }

    @Test
    void theAuditorRoleStandsAlone() {
        assertEquals(EnumSet.of(Role.AUDITOR), UserRules.validateRoles(List.of(Role.AUDITOR)));
        assertRolesRejected(List.of(Role.AUDITOR, Role.EMPLOYEE));
        assertRolesRejected(List.of(Role.ADMIN, Role.AUDITOR));
    }

    @Test
    void theAuditorRoleCannotBeExtendedWithExtraPermissions() {
        assertEquals(Set.of(), UserRules.validateExtraPermissions(EnumSet.of(Role.AUDITOR), List.of()));
        ApiException error = assertThrows(ApiException.class,
                () -> UserRules.validateExtraPermissions(EnumSet.of(Role.AUDITOR), List.of(Permission.KB_EDIT)));
        assertEquals("extraPermissions", error.fieldErrors().get(0).field());
    }

    @Test
    void otherRolesMayBeExtended() {
        assertEquals(EnumSet.of(Permission.SLA_MANAGE),
                UserRules.validateExtraPermissions(EnumSet.of(Role.AGENT), List.of(Permission.SLA_MANAGE)));
    }

    // ---- lock-out protection ------------------------------------------------------------------

    @Test
    void anAdministratorCannotDisableOrDemoteThemselves() {
        assertBlocked(ME, ME, true, true, UserStatus.DISABLED, EnumSet.of(Role.ADMIN), 5);
        assertBlocked(ME, ME, true, true, UserStatus.ACTIVE, EnumSet.of(Role.AGENT), 5);
    }

    @Test
    void anAdministratorCanEditTheirOwnNameAndKeepTheirRole() {
        assertDoesNotThrow(() -> UserRules.assertUpdateAllowed(ME, ME, true, true, UserStatus.ACTIVE,
                EnumSet.of(Role.ADMIN), 1));
    }

    @Test
    void theLastActiveAdministratorCanBeNeitherDisabledNorDemotedByAnotherAccount() {
        assertBlocked(ME, OTHER, true, true, UserStatus.DISABLED, EnumSet.of(Role.ADMIN), 1);
        assertBlocked(ME, OTHER, true, true, UserStatus.ACTIVE, EnumSet.of(Role.TEAM_LEAD), 1);
    }

    @Test
    void anAdministratorCanBeDisabledOrDemotedWhenAnotherOneRemains() {
        assertDoesNotThrow(() -> UserRules.assertUpdateAllowed(ME, OTHER, true, true, UserStatus.DISABLED,
                EnumSet.of(Role.ADMIN), 2));
        assertDoesNotThrow(() -> UserRules.assertUpdateAllowed(ME, OTHER, true, true, UserStatus.ACTIVE,
                EnumSet.of(Role.AGENT), 2));
    }

    @Test
    void peopleWhoAreNotAdministratorsAreNotAffectedByTheAdministratorCount() {
        assertDoesNotThrow(() -> UserRules.assertUpdateAllowed(ME, OTHER, false, false, UserStatus.DISABLED,
                EnumSet.of(Role.AGENT), 1));
    }

    @Test
    void aDisabledAdministratorCanBeReenabledEvenWhenNoActiveAdministratorIsLeft() {
        assertDoesNotThrow(() -> UserRules.assertUpdateAllowed(ME, OTHER, true, false, UserStatus.ACTIVE,
                EnumSet.of(Role.ADMIN), 0));
    }

    private static void assertRolesRejected(List<Role> roles) {
        ApiException error = assertThrows(ApiException.class, () -> UserRules.validateRoles(roles));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("roles", error.fieldErrors().get(0).field());
    }

    private static void assertBlocked(UUID actor, UUID target, boolean admin, boolean activeAdmin, UserStatus status,
                                      Set<Role> roles, long activeAdmins) {
        ApiException error = assertThrows(ApiException.class,
                () -> UserRules.assertUpdateAllowed(actor, target, admin, activeAdmin, status, roles, activeAdmins));
        assertEquals(ErrorCode.BUSINESS_RULE_VIOLATION, error.code());
        assertTrue(error.getMessage().length() > 10);
    }
}
