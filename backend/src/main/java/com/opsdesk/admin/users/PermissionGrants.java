package com.opsdesk.admin.users;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Which permissions an administrator may add to a person on top of their roles. Only low-risk, additive capabilities are
 * grantable: nothing that manages users, settings or the audit trail, and nothing that widens which tickets are visible.
 */
public final class PermissionGrants {

    public static final Set<Permission> GRANTABLE = Collections.unmodifiableSet(EnumSet.of(
            Permission.SLA_MANAGE, Permission.KB_EDIT, Permission.KB_PUBLISH, Permission.ANALYTICS_TEAM,
            Permission.ANALYTICS_ORG, Permission.AI_INSIGHTS, Permission.TEAM_VIEW));

    private PermissionGrants() {}

    /**
     * The extra permissions to store: every requested permission must be grantable; those the roles already give are
     * dropped (so a form that resends the full list never fails after a role change). The result is in enum order.
     */
    public static Set<Permission> normalize(Collection<Role> roles, Collection<Permission> requested) {
        EnumSet<Permission> result = EnumSet.noneOf(Permission.class);
        if (requested == null) {
            return result;
        }
        Set<Permission> fromRoles = Role.permissionsOf(roles);
        for (Permission permission : requested) {
            if (permission == null) {
                continue;
            }
            if (!GRANTABLE.contains(permission)) {
                throw ApiException.validation("extraPermissions",
                        permission.name() + " cannot be granted individually.");
            }
            if (!fromRoles.contains(permission)) {
                result.add(permission);
            }
        }
        return result;
    }
}
