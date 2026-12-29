package com.opsdesk.admin.users;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PermissionGrantsTest {

    @Test
    void onlyAdditiveLowRiskPermissionsCanBeGrantedIndividually() {
        assertEquals(EnumSet.of(Permission.SLA_MANAGE, Permission.KB_EDIT, Permission.KB_PUBLISH,
                Permission.ANALYTICS_TEAM, Permission.ANALYTICS_ORG, Permission.AI_INSIGHTS, Permission.TEAM_VIEW),
                PermissionGrants.GRANTABLE);
        for (Permission dangerous : List.of(Permission.USER_MANAGE, Permission.SETTINGS_MANAGE, Permission.AUDIT_VIEW,
                Permission.AUDIT_EXPORT, Permission.TICKET_VIEW_ALL, Permission.TEAM_MANAGE, Permission.AI_CONFIGURE)) {
            assertFalse(PermissionGrants.GRANTABLE.contains(dangerous), dangerous + " must not be grantable");
        }
    }

    @Test
    void permissionsTheRolesAlreadyGiveAreDroppedSoAResentListNeverFails() {
        // AGENT already has TEAM_VIEW and KB_EDIT
        Set<Permission> result = PermissionGrants.normalize(List.of(Role.AGENT),
                List.of(Permission.TEAM_VIEW, Permission.KB_EDIT, Permission.SLA_MANAGE));
        assertEquals(EnumSet.of(Permission.SLA_MANAGE), result);
    }

    @Test
    void anUngrantablePermissionIsRejectedOnTheExtraPermissionsField() {
        ApiException error = assertThrows(ApiException.class,
                () -> PermissionGrants.normalize(List.of(Role.AGENT), List.of(Permission.USER_MANAGE)));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("extraPermissions", error.fieldErrors().get(0).field());
        assertTrue(error.fieldErrors().get(0).message().contains("USER_MANAGE"));
    }

    @Test
    void anUngrantablePermissionIsRejectedEvenWhenTheRolesWouldAlreadyGiveIt() {
        // the check is on what may be stored, not on what happens to be redundant
        assertThrows(ApiException.class,
                () -> PermissionGrants.normalize(List.of(Role.ADMIN), List.of(Permission.USER_MANAGE)));
    }

    @Test
    void nullAndEmptyInputGiveAnEmptySetAndNullEntriesAreIgnored() {
        assertTrue(PermissionGrants.normalize(List.of(Role.EMPLOYEE), null).isEmpty());
        assertTrue(PermissionGrants.normalize(List.of(Role.EMPLOYEE), List.of()).isEmpty());
        assertEquals(EnumSet.of(Permission.KB_EDIT),
                PermissionGrants.normalize(List.of(Role.EMPLOYEE), Arrays.asList(null, Permission.KB_EDIT)));
    }

    @Test
    void theResultFollowsEnumOrderWhateverTheRequestOrder() {
        Set<Permission> result = PermissionGrants.normalize(List.of(Role.EMPLOYEE),
                List.of(Permission.ANALYTICS_ORG, Permission.KB_EDIT, Permission.SLA_MANAGE));
        List<Permission> expected = new java.util.ArrayList<>(
                List.of(Permission.ANALYTICS_ORG, Permission.KB_EDIT, Permission.SLA_MANAGE));
        expected.sort(java.util.Comparator.naturalOrder()); // declaration order of the enum
        assertEquals(expected, List.copyOf(result));
    }
}
