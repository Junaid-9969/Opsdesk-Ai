package com.opsdesk.notifications.plan;

/** The ten kinds of notification. The names are stored in {@code notifications.type} and {@code notification_settings.event_type}. */
public enum NotificationType {
    TICKET_CREATED,
    TICKET_ASSIGNED,
    TICKET_REASSIGNED,
    COMMENT_ADDED,
    AGENT_RESPONSE,
    STATUS_CHANGED,
    SLA_WARNING,
    SLA_BREACHED,
    TICKET_RESOLVED,
    TICKET_REOPENED
}
