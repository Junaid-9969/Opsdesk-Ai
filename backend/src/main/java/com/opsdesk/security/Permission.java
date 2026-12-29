package com.opsdesk.security;

/**
 * Fine-grained permissions. Endpoints are protected with {@code @PreAuthorize("hasAuthority('TICKET_EDIT')")};
 * a permission name is also the authority string. Roles are only bundles of permissions
 * (see {@link Role}); an administrator can additionally grant single permissions to one user.
 *
 * <p>Holding a permission is necessary but not always sufficient: ticket permissions are further scoped
 * to the tickets the caller may see (own, assigned, own teams, all), which services enforce through
 * {@link com.opsdesk.tickets.domain.TicketVisibility}. The full matrix is in docs/permission-matrix.md.
 */
public enum Permission {
    // Tickets
    TICKET_CREATE,
    TICKET_VIEW_OWN,
    TICKET_VIEW_TEAM,
    TICKET_VIEW_ALL,
    TICKET_COMMENT_PUBLIC,
    TICKET_COMMENT_INTERNAL,
    TICKET_EDIT,
    TICKET_ASSIGN_SELF,
    TICKET_ASSIGN_TEAM,
    TICKET_TRANSITION,
    TICKET_ATTACH,
    // Knowledge base
    KB_VIEW,
    KB_VIEW_STAFF,
    KB_EDIT,
    KB_PUBLISH,
    // AI
    AI_SELF_SERVICE,
    AI_ASSIST,
    AI_INSIGHTS,
    AI_CONFIGURE,
    // Analytics
    ANALYTICS_PERSONAL,
    ANALYTICS_TEAM,
    ANALYTICS_ORG,
    // SLA
    SLA_VIEW,
    SLA_MANAGE,
    // Administration
    TEAM_VIEW,
    TEAM_MANAGE,
    USER_MANAGE,
    CATEGORY_MANAGE,
    SETTINGS_MANAGE,
    // Audit
    AUDIT_VIEW,
    AUDIT_EXPORT;

    /** Name of the Spring Security authority that represents this permission. */
    public String authority() {
        return name();
    }
}
