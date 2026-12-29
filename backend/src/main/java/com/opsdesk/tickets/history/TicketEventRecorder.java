package com.opsdesk.tickets.history;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.FlatJson;
import com.opsdesk.common.util.Texts;
import com.opsdesk.common.web.CorrelationIdFilter;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.TicketEventType;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Appends to the immutable ticket history (table ticket_events) and, for significant lifecycle events, mirrors the
 * entry into the organisation-wide audit trail. Every module that changes something about a ticket calls
 * {@link #record} in the same transaction as the change.
 *
 * <p>Writing guidelines
 * <ul>
 *   <li>{@code summary} is one plain sentence without the actor's name (the UI shows the actor separately):
 *       "Status changed from New to Triaged", "Assigned to Priya Nair", "Priority raised from Medium to High".
 *   <li>{@code details} is a flat map of short strings (from/to values, ids, reasons). Never put comment text, file
 *       contents, AI prompts or secrets into it.
 *   <li>Use {@link CommentVisibility#INTERNAL} for events that only staff may see (internal notes, internal
 *       attachments, assignments to colleagues' queues are public).
 *   <li>Pass {@code actorId == null} for system actions (scheduler, auto-close).
 * </ul>
 */
@Component
public class TicketEventRecorder {

    private final JdbcClient jdbc;
    private final AuditService audit;

    public TicketEventRecorder(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Appends a history entry stamped with {@code at} and returns its id. */
    public UUID record(UUID ticketId, String ticketNumber, TicketEventType type, UUID actorId,
                       CommentVisibility visibility, String summary, Map<String, String> details, Instant at) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO ticket_events
                            (id, ticket_id, event_type, actor_id, visibility, summary, details, correlation_id, created_at)
                        VALUES (:id, :ticket, :type, :actor, :visibility, :summary, :details, :correlation, :at)
                        """)
                .param("id", id)
                .param("ticket", ticketId)
                .param("type", type.name())
                .param("actor", actorId)
                .param("visibility", visibility.name())
                .param("summary", Texts.truncate(summary, 500))
                .param("details", FlatJson.write(details))
                .param("correlation", Texts.truncate(CorrelationIdFilter.currentId(), 64))
                .param("at", Jdbc.ts(at))
                .update();

        if (type.isAudited()) {
            Map<String, String> auditDetails = new HashMap<>(details == null ? Map.of() : details);
            auditDetails.put("ticketNumber", ticketNumber);
            String auditSummary = ticketNumber + ": " + summary;
            if (actorId == null) {
                audit.recordSystem(AuditAction.ticket(type), AuditEntityType.TICKET, ticketId, auditSummary, auditDetails);
            } else {
                audit.record(AuditAction.ticket(type), AuditEntityType.TICKET, ticketId, auditSummary, auditDetails);
            }
        }
        return id;
    }

    /** Shorthand for a public event. */
    public UUID record(UUID ticketId, String ticketNumber, TicketEventType type, UUID actorId, String summary,
                       Map<String, String> details, Instant at) {
        return record(ticketId, ticketNumber, type, actorId, CommentVisibility.PUBLIC, summary, details, at);
    }
}
