package com.opsdesk.tickets.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Kinds of entries in the immutable ticket history (table ticket_events). Mirrors {@code TicketEventType}
 * in api.models.ts.
 */
public enum TicketEventType {
    CREATED,
    STATUS_CHANGED,
    ASSIGNED,
    REASSIGNED,
    UNASSIGNED,
    TEAM_CHANGED,
    PRIORITY_CHANGED,
    CATEGORY_CHANGED,
    FIELDS_UPDATED,
    COMMENT_ADDED,
    INTERNAL_NOTE_ADDED,
    ATTACHMENT_ADDED,
    ATTACHMENT_REMOVED,
    LINK_ADDED,
    LINK_REMOVED,
    SLA_WARNING,
    SLA_BREACHED,
    SLA_PAUSED,
    SLA_RESUMED,
    RESOLVED,
    CLOSED,
    AUTO_CLOSED,
    REOPENED;

    /**
     * The lifecycle events that are mirrored into the organisation-wide audit trail. Comment and note events
     * are deliberately absent: the audit trail records that things happened to a ticket, not what people wrote.
     */
    private static final Set<TicketEventType> AUDITED = EnumSet.of(
            CREATED, STATUS_CHANGED, ASSIGNED, REASSIGNED, UNASSIGNED, TEAM_CHANGED, PRIORITY_CHANGED,
            CATEGORY_CHANGED, SLA_BREACHED, RESOLVED, CLOSED, AUTO_CLOSED, REOPENED,
            ATTACHMENT_ADDED, ATTACHMENT_REMOVED);

    public boolean isAudited() {
        return AUDITED.contains(this);
    }
}
