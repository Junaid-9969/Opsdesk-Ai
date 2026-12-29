package com.opsdesk.analytics.service;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.audit.AuditAction;
import com.opsdesk.common.jdbc.Jdbc;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Figures for the auditor dashboard. They are counts over the audit trail, plus one count of SLA breaches: nothing that
 * identifies a ticket, its title or its content, because the auditor role has no access to ticket data.
 */
@Component
class AuditMetrics {

    /** Rolling windows ending now, not calendar days. */
    record Counts(long last24h, long last7d, long adminChanges30d, long permissionChanges30d) {}

    private final JdbcClient jdbc;

    AuditMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Counts counts(Instant now) {
        Instant d1 = now.minusSeconds(24 * 3600L);
        Instant d7 = now.minusSeconds(7 * 24 * 3600L);
        Instant d30 = now.minusSeconds(30 * 24 * 3600L);
        return jdbc.sql("""
                SELECT COUNT(*) FILTER (WHERE occurred_at >= :d1) AS last_24h,
                       COUNT(*) FILTER (WHERE occurred_at >= :d7) AS last_7d,
                       COUNT(*) FILTER (WHERE action IN (:adminActions)) AS admin_changes,
                       COUNT(*) FILTER (WHERE action IN (:permissionActions)) AS permission_changes
                  FROM audit_events
                 WHERE occurred_at >= :d30
                """)
                .param("d1", Jdbc.ts(d1))
                .param("d7", Jdbc.ts(d7))
                .param("d30", Jdbc.ts(d30))
                .param("adminActions", AuditAction.ADMIN_CHANGES)
                .param("permissionActions", AuditAction.PERMISSION_CHANGES)
                .query((rs, n) -> new Counts(rs.getLong("last_24h"), rs.getLong("last_7d"),
                        rs.getLong("admin_changes"), rs.getLong("permission_changes")))
                .single();
    }

    /** The most frequent actions of the last 30 days. */
    List<LabelCount> actionBreakdown(Instant now, int limit) {
        return jdbc.sql("""
                SELECT action AS label, COUNT(*) AS n
                  FROM audit_events
                 WHERE occurred_at >= :d30
                 GROUP BY action
                 ORDER BY n DESC, action
                 LIMIT :limit
                """)
                .param("d30", Jdbc.ts(now.minusSeconds(30 * 24 * 3600L)))
                .param("limit", limit)
                .query((rs, n) -> new LabelCount(rs.getString("label"), rs.getLong("n")))
                .list();
    }

    /** Tickets that breached a first-response or a resolution deadline in the last 30 days. */
    long slaBreaches30d(Instant now) {
        Instant d30 = now.minusSeconds(30 * 24 * 3600L);
        return jdbc.sql("""
                SELECT COUNT(*) FROM ticket_sla
                 WHERE res_breached_at >= :d30 OR fr_breached_at >= :d30
                """)
                .param("d30", Jdbc.ts(d30))
                .query(Long.class)
                .single();
    }
}
