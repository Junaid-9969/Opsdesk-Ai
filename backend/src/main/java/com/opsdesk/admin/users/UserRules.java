package com.opsdesk.admin.users;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.users.UserStatus;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/** The rules of user administration that need no database, so that they can be tested exhaustively. */
public final class UserRules {

    private UserRules() {}

    /**
     * At least one role. The auditor role stands alone: someone who can export the audit trail must not also be able to
     * change what it records (separation of duties).
     */
    public static Set<Role> validateRoles(Collection<Role> requested) {
        if (requested == null || requested.stream().noneMatch(role -> role != null)) {
            throw ApiException.validation("roles", "Choose at least one role.");
        }
        EnumSet<Role> roles = EnumSet.noneOf(Role.class);
        requested.stream().filter(role -> role != null).forEach(roles::add);
        if (roles.contains(Role.AUDITOR) && roles.size() > 1) {
            throw ApiException.validation("roles",
                    "The auditor role cannot be combined with other roles (separation of duties).");
        }
        return roles;
    }

    /** Validated extra permissions for these roles; the read-only auditor role cannot be extended at all. */
    public static Set<Permission> validateExtraPermissions(Set<Role> roles, Collection<Permission> requested) {
        Set<Permission> extra = PermissionGrants.normalize(roles, requested);
        if (roles.contains(Role.AUDITOR) && !extra.isEmpty()) {
            throw ApiException.validation("extraPermissions", "The auditor role cannot be extended with extra permissions.");
        }
        return extra;
    }

    /**
     * Guards against locking everybody out: an administrator cannot disable or demote themselves, and the last active
     * administrator can be neither disabled nor demoted.
     *
     * @param targetIsAdmin       the person currently has the ADMIN role
     * @param targetIsActiveAdmin ... and the account is active
     * @param activeAdminCount    active administrators right now (including the target when applicable)
     */
    public static void assertUpdateAllowed(UUID actorId, UUID targetId, boolean targetIsAdmin,
                                           boolean targetIsActiveAdmin, UserStatus newStatus, Set<Role> newRoles,
                                           long activeAdminCount) {
        boolean disables = newStatus == UserStatus.DISABLED;
        boolean demotes = targetIsAdmin && !newRoles.contains(Role.ADMIN);
        if (actorId.equals(targetId) && (disables || demotes)) {
            throw ApiException.businessRule("You cannot disable or demote your own account.");
        }
        if (targetIsActiveAdmin && (disables || demotes) && activeAdminCount <= 1) {
            throw ApiException.businessRule("At least one active administrator must remain.");
        }
    }
}
