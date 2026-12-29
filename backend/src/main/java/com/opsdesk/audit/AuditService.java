package com.opsdesk.audit;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.common.util.FlatJson;
import com.opsdesk.common.util.Texts;
import com.opsdesk.common.web.CorrelationIdFilter;
import com.opsdesk.common.web.RequestContext;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.CurrentUser;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Writes the audit trail (table audit_events, append-only by trigger). It is separate from application logging on
 * purpose: audit rows are business records that survive log rotation and can be queried, exported and reviewed by an
 * auditor.
 *
 * <p>The insert joins the caller's transaction, so an audited change and its audit row commit or roll back together.
 * Never put secrets, passwords, comment text or AI prompts into {@code summary} or {@code details}.
 */
@Service
public class AuditService {

    private final JdbcClient jdbc;
    private final CurrentUser currentUser;
    private final Clock clock;

    public AuditService(JdbcClient jdbc, CurrentUser currentUser, Clock clock) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Records an action by the signed-in user (or the system when called outside of a request). */
    public void record(String action, String entityType, Object entityId, String summary, Map<String, String> details) {
        Optional<AppUser> actor = currentUser.optional();
        insert(actor.map(AppUser::getId).orElse(null), actor.map(AppUser::getEmail).orElse(null),
                action, entityType, entityId, summary, details);
    }

    /** Records an action that was not performed by a signed-in user: scheduler, auto-close, failed sign-in. */
    public void recordSystem(String action, String entityType, Object entityId, String summary, Map<String, String> details) {
        insert(null, null, action, entityType, entityId, summary, details);
    }

    /** Records an action for an explicit actor, e.g. a sign-in that has just succeeded (no security context yet). */
    public void recordAs(UUID actorId, String actorEmail, String action, String entityType, Object entityId,
                         String summary, Map<String, String> details) {
        insert(actorId, actorEmail, action, entityType, entityId, summary, details);
    }

    /** The newest audit rows, for dashboards. Search and export live in the admin module. */
    public List<AuditEventDto> recent(int limit) {
        return jdbc.sql("""
                        SELECT a.id, a.occurred_at, a.actor_id, u.display_name AS actor_name,
                               COALESCE(a.actor_email, u.email) AS actor_email, a.action, a.entity_type,
                               a.entity_id, a.summary, a.details, a.correlation_id, a.client_ip
                          FROM audit_events a LEFT JOIN users u ON u.id = a.actor_id
                         ORDER BY a.occurred_at DESC, a.id DESC
                         LIMIT :limit
                        """)
                .param("limit", Math.max(1, Math.min(limit, 100)))
                .query((rs, rowNum) -> {
                    UUID actorId = Jdbc.uuid(rs, "actor_id");
                    UserRef actor = actorId == null ? null
                            : new UserRef(actorId, rs.getString("actor_name"), rs.getString("actor_email"));
                    return new AuditEventDto(Jdbc.uuid(rs, "id"), Jdbc.instant(rs, "occurred_at"), actor,
                            rs.getString("action"), rs.getString("entity_type"), rs.getString("entity_id"),
                            rs.getString("summary"), FlatJson.read(rs.getString("details")),
                            rs.getString("correlation_id"), rs.getString("client_ip"));
                })
                .list();
    }

    private void insert(UUID actorId, String actorEmail, String action, String entityType, Object entityId,
                        String summary, Map<String, String> details) {
        jdbc.sql("""
                        INSERT INTO audit_events
                            (id, occurred_at, actor_id, actor_email, action, entity_type, entity_id, summary, details,
                             correlation_id, client_ip)
                        VALUES (:id, :at, :actorId, :actorEmail, :action, :entityType, :entityId, :summary, :details,
                                :correlationId, :clientIp)
                        """)
                .param("id", UUID.randomUUID())
                .param("at", Jdbc.ts(clock.instant()))
                .param("actorId", actorId)
                .param("actorEmail", Texts.truncate(actorEmail, 254))
                .param("action", Texts.truncate(action, 60))
                .param("entityType", Texts.truncate(entityType, 40))
                .param("entityId", entityId == null ? null : Texts.truncate(entityId.toString(), 64))
                .param("summary", Texts.truncate(summary, 500))
                .param("details", FlatJson.write(details))
                .param("correlationId", Texts.truncate(CorrelationIdFilter.currentId(), 64))
                .param("clientIp", Texts.truncate(RequestContext.clientIp().orElse(null), 45))
                .update();
    }
}
