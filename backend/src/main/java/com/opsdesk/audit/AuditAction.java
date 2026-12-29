package com.opsdesk.audit;

import com.opsdesk.tickets.domain.TicketEventType;
import java.util.Set;

/**
 * Names of audited actions (column audit_events.action). Plain strings so that a module can add its own without
 * touching an enum; keep them UPPER_SNAKE_CASE, at most 60 characters.
 */
public final class AuditAction {

    // Authentication
    public static final String LOGIN_SUCCEEDED = "LOGIN_SUCCEEDED";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String LOGOUT = "LOGOUT";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";

    // Users and access
    public static final String USER_CREATED = "USER_CREATED";
    public static final String USER_UPDATED = "USER_UPDATED";
    public static final String USER_ROLES_CHANGED = "USER_ROLES_CHANGED";
    public static final String USER_PERMISSIONS_CHANGED = "USER_PERMISSIONS_CHANGED";
    public static final String USER_DISABLED = "USER_DISABLED";
    public static final String USER_ENABLED = "USER_ENABLED";
    public static final String USER_PASSWORD_RESET = "USER_PASSWORD_RESET";
    public static final String TEAM_CREATED = "TEAM_CREATED";
    public static final String TEAM_UPDATED = "TEAM_UPDATED";
    public static final String TEAM_MEMBERS_CHANGED = "TEAM_MEMBERS_CHANGED";

    // Configuration
    public static final String CATEGORY_CREATED = "CATEGORY_CREATED";
    public static final String CATEGORY_UPDATED = "CATEGORY_UPDATED";
    public static final String SLA_POLICY_CREATED = "SLA_POLICY_CREATED";
    public static final String SLA_POLICY_UPDATED = "SLA_POLICY_UPDATED";
    public static final String CALENDAR_CREATED = "CALENDAR_CREATED";
    public static final String CALENDAR_UPDATED = "CALENDAR_UPDATED";
    public static final String SETTING_CHANGED = "SETTING_CHANGED";
    public static final String NOTIFICATION_SETTINGS_CHANGED = "NOTIFICATION_SETTINGS_CHANGED";
    public static final String AI_CONFIG_CHANGED = "AI_CONFIG_CHANGED";

    // Knowledge base
    public static final String KB_ARTICLE_CREATED = "KB_ARTICLE_CREATED";
    public static final String KB_ARTICLE_UPDATED = "KB_ARTICLE_UPDATED";
    public static final String KB_ARTICLE_PUBLISHED = "KB_ARTICLE_PUBLISHED";
    public static final String KB_ARTICLE_ARCHIVED = "KB_ARTICLE_ARCHIVED";
    public static final String KB_ARTICLE_UNPUBLISHED = "KB_ARTICLE_UNPUBLISHED";
    public static final String KB_ARTICLE_DELETED = "KB_ARTICLE_DELETED";

    // Audit and system
    public static final String AUDIT_EXPORTED = "AUDIT_EXPORTED";
    public static final String REPORT_EXPORTED = "REPORT_EXPORTED";
    public static final String BOOTSTRAP_ADMIN_CREATED = "BOOTSTRAP_ADMIN_CREATED";
    public static final String DEMO_DATA_SEEDED = "DEMO_DATA_SEEDED";

    /** Changes to who may do what: shown separately on the auditor dashboard. */
    public static final Set<String> PERMISSION_CHANGES = Set.of(
            USER_ROLES_CHANGED, USER_PERMISSIONS_CHANGED, USER_DISABLED, USER_ENABLED, TEAM_MEMBERS_CHANGED);

    /** Every administrative configuration change (a superset of the permission changes). */
    public static final Set<String> ADMIN_CHANGES = Set.of(
            USER_CREATED, USER_UPDATED, USER_ROLES_CHANGED, USER_PERMISSIONS_CHANGED, USER_DISABLED, USER_ENABLED,
            USER_PASSWORD_RESET, TEAM_CREATED, TEAM_UPDATED, TEAM_MEMBERS_CHANGED, CATEGORY_CREATED, CATEGORY_UPDATED,
            SLA_POLICY_CREATED, SLA_POLICY_UPDATED, CALENDAR_CREATED, CALENDAR_UPDATED, SETTING_CHANGED,
            NOTIFICATION_SETTINGS_CHANGED, AI_CONFIG_CHANGED);

    /** Audit action for a ticket lifecycle event, e.g. {@code TICKET_STATUS_CHANGED}. */
    public static String ticket(TicketEventType type) {
        return "TICKET_" + type.name();
    }

    private AuditAction() {}
}
