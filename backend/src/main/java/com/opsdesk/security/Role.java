package com.opsdesk.security;

import static com.opsdesk.security.Permission.*;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * The five roles and the permissions each one carries. This enum is the single source of truth for the
 * role -> permission matrix (documented in docs/permission-matrix.md and covered by RoleTest).
 *
 * <p>Design notes
 * <ul>
 *   <li>A user may hold several roles; their permissions are the union.
 *   <li>TEAM_LEAD is an AGENT plus team supervision. A team lead's reach is limited to the teams they lead
 *       (membership with team_role = LEAD), not to the whole organisation.
 *   <li>SLA_MANAGE is deliberately <em>not</em> part of TEAM_LEAD: an administrator grants it to individual team
 *       leads as an extra permission.
 *   <li>ADMIN holds every permission except AUDIT_EXPORT: audit data can be viewed by administrators, but only the
 *       AUDITOR role may export it (separation of duties).
 *   <li>AUDITOR is read-only and sees audit data only; it cannot read ticket content.
 * </ul>
 */
public enum Role {
    EMPLOYEE(Matrix.EMPLOYEE),
    AGENT(Matrix.AGENT),
    TEAM_LEAD(Matrix.TEAM_LEAD),
    ADMIN(Matrix.ADMIN),
    AUDITOR(Matrix.AUDITOR);

    private final Set<Permission> permissions;

    Role(Set<Permission> permissions) {
        this.permissions = Set.copyOf(permissions);
    }

    public Set<Permission> permissions() {
        return permissions;
    }

    /** Authority string of the role itself, for {@code hasRole}-style checks. */
    public String authority() {
        return "ROLE_" + name();
    }

    /** The union of the permissions of all given roles. */
    public static Set<Permission> permissionsOf(Collection<Role> roles) {
        Set<Permission> result = EnumSet.noneOf(Permission.class);
        for (Role role : roles) {
            result.addAll(role.permissions);
        }
        return result;
    }

    /** Role -> permission sets, kept in a nested class so the enum constants can be built from it. */
    private static final class Matrix {

        static final Set<Permission> EMPLOYEE = EnumSet.of(
                TICKET_CREATE, TICKET_VIEW_OWN, TICKET_COMMENT_PUBLIC, TICKET_ATTACH,
                KB_VIEW, AI_SELF_SERVICE, ANALYTICS_PERSONAL);

        static final Set<Permission> AGENT = union(EMPLOYEE, EnumSet.of(
                TICKET_VIEW_TEAM, TICKET_COMMENT_INTERNAL, TICKET_EDIT, TICKET_ASSIGN_SELF, TICKET_TRANSITION,
                KB_VIEW_STAFF, KB_EDIT, AI_ASSIST, SLA_VIEW, TEAM_VIEW));

        static final Set<Permission> TEAM_LEAD = union(AGENT, EnumSet.of(
                TICKET_ASSIGN_TEAM, KB_PUBLISH, AI_INSIGHTS, ANALYTICS_TEAM));

        static final Set<Permission> ADMIN = complement(EnumSet.of(AUDIT_EXPORT));

        static final Set<Permission> AUDITOR = EnumSet.of(AUDIT_VIEW, AUDIT_EXPORT);

        private static Set<Permission> union(Set<Permission> base, Set<Permission> extra) {
            Set<Permission> all = EnumSet.copyOf(base);
            all.addAll(extra);
            return all;
        }

        private static Set<Permission> complement(Set<Permission> excluded) {
            Set<Permission> all = EnumSet.allOf(Permission.class);
            all.removeAll(excluded);
            return all;
        }
    }
}
