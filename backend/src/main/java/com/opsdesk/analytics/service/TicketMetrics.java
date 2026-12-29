package com.opsdesk.analytics.service;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.analytics.dto.ActivityItem;
import com.opsdesk.analytics.dto.AdminDashboard.AgentPerformance;
import com.opsdesk.analytics.dto.AgentWorkload;
import com.opsdesk.analytics.service.AnalyticsScope.Scope;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.tickets.domain.TicketSql;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Every SQL statement behind the dashboards, in one place, so that "open", "overdue" or "resolved in the period" mean
 * the same thing on every page. docs/metrics.md defines each figure; the definitions here are the source of truth.
 *
 * <p>All statements read the tickets table as {@code t} and the SLA table as {@code s}, narrowed by an
 * {@link Scope} that comes from the role of the viewer. The SQL text is built from constants only; everything that
 * varies (ids, dates) is a bind parameter.
 */
@Component
class TicketMetrics {

    // ---- the definitions ------------------------------------------------------------------------

    /** Not RESOLVED or CLOSED. A reopened ticket is open again, and reopening clears resolved_at. */
    static final String OPEN = TicketSql.IS_OPEN;

    private static final String RES = "COALESCE(s.res_state, 'NONE')";
    private static final String FR = "COALESCE(s.fr_state, 'NONE')";

    /** A deadline has been missed that still matters: the resolution clock, or an unanswered first response. */
    private static final String BREACHED_NOW =
            "(" + RES + " = 'BREACHED' OR (" + FR + " = 'BREACHED' AND t.first_response_at IS NULL))";

    /** Open and a deadline has been missed. */
    static final String OVERDUE = "(" + OPEN + " AND " + BREACHED_NOW + ")";

    /** Open, not yet overdue, and a clock has passed its warning threshold. */
    static final String AT_RISK = "(" + OPEN + " AND NOT " + BREACHED_NOW + " AND (" + RES + " = 'AT_RISK' OR " + FR
            + " = 'AT_RISK'))";

    static final String CREATED_IN_PERIOD = "t.created_at >= :start AND t.created_at < :end";
    static final String RESOLVED_IN_PERIOD = "t.resolved_at >= :start AND t.resolved_at < :end";

    /** Order in which statuses are shown (workflow order). */
    static final List<String> STATUS_ORDER = List.of("NEW", "TRIAGED", "IN_PROGRESS", "WAITING_FOR_USER", "REOPENED",
            "RESOLVED", "CLOSED");

    static final List<String> OPEN_STATUS_ORDER = List.of("NEW", "TRIAGED", "IN_PROGRESS", "WAITING_FOR_USER",
            "REOPENED");

    static final List<String> PRIORITY_ORDER = List.of("CRITICAL", "HIGH", "MEDIUM", "LOW");

    private static final String FROM = " FROM tickets t LEFT JOIN ticket_sla s ON s.ticket_id = t.id";

    // ---- results ---------------------------------------------------------------------------------

    /** The headline counts of a scope; one pass over its tickets. */
    record Headline(long total, long open, long active, long waiting, long unassigned, long overdue, long atRisk,
                    long highPriorityOpen, long created, long resolved) {}

    /** Resolution clocks that concluded in the period. */
    record SlaOutcome(long met, long breached) {

        Double percent() {
            return MetricMath.percent(met, met + breached);
        }
    }

    private final JdbcClient jdbc;

    TicketMetrics(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ---- counts ----------------------------------------------------------------------------------

    Headline headline(Scope scope, Period period) {
        String sql = build("""
                SELECT COUNT(*) AS total,
                       COUNT(*) FILTER (WHERE @OPEN@) AS open_count,
                       COUNT(*) FILTER (WHERE @OPEN@ AND t.status <> 'WAITING_FOR_USER') AS active_count,
                       COUNT(*) FILTER (WHERE t.status = 'WAITING_FOR_USER') AS waiting_count,
                       COUNT(*) FILTER (WHERE @OPEN@ AND t.assignee_id IS NULL) AS unassigned_count,
                       COUNT(*) FILTER (WHERE @OVERDUE@) AS overdue_count,
                       COUNT(*) FILTER (WHERE @AT_RISK@) AS at_risk_count,
                       COUNT(*) FILTER (WHERE @OPEN@ AND t.priority IN ('CRITICAL', 'HIGH')) AS high_count,
                       COUNT(*) FILTER (WHERE @CREATED@) AS created_count,
                       COUNT(*) FILTER (WHERE @RESOLVED@) AS resolved_count
                @FROM@ WHERE @SCOPE@
                """, scope);
        return jdbc.sql(sql).params(bind(scope, period))
                .query((rs, n) -> new Headline(rs.getLong("total"), rs.getLong("open_count"), rs.getLong("active_count"),
                        rs.getLong("waiting_count"), rs.getLong("unassigned_count"), rs.getLong("overdue_count"),
                        rs.getLong("at_risk_count"), rs.getLong("high_count"), rs.getLong("created_count"),
                        rs.getLong("resolved_count")))
                .single();
    }

    /** Tickets of the scope that also satisfy {@code condition} (a constant SQL condition on t and s). */
    long count(Scope scope, Period periodOrNull, String condition) {
        String sql = build("SELECT COUNT(*) @FROM@ WHERE @SCOPE@ AND (" + condition + ")", scope);
        return jdbc.sql(sql).params(bind(scope, periodOrNull)).query(Long.class).single();
    }

    SlaOutcome slaOutcome(Scope scope, Period period) {
        String sql = build("""
                SELECT COUNT(*) FILTER (WHERE s.res_met_at >= :start AND s.res_met_at < :end) AS met,
                       COUNT(*) FILTER (WHERE s.res_breached_at >= :start AND s.res_breached_at < :end) AS breached
                  FROM ticket_sla s JOIN tickets t ON t.id = s.ticket_id
                 WHERE @SCOPE@
                   AND ((s.res_met_at >= :start AND s.res_met_at < :end)
                     OR (s.res_breached_at >= :start AND s.res_breached_at < :end))
                """, scope);
        return jdbc.sql(sql).params(bind(scope, period))
                .query((rs, n) -> new SlaOutcome(rs.getLong("met"), rs.getLong("breached")))
                .single();
    }

    /** Minutes from creation to the first public answer, over tickets created in the period that have one. */
    Double avgFirstResponseMinutes(Scope scope, Period period) {
        return scalar(build("""
                SELECT AVG(EXTRACT(EPOCH FROM (t.first_response_at - t.created_at)) / 60.0) AS v
                  FROM tickets t
                 WHERE @SCOPE@ AND @CREATED@ AND t.first_response_at IS NOT NULL
                """, scope), bind(scope, period));
    }

    /** Minutes from creation to resolution, over tickets resolved in the period. */
    Double avgResolutionMinutes(Scope scope, Period period) {
        return scalar(build("""
                SELECT AVG(EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 60.0) AS v
                  FROM tickets t
                 WHERE @SCOPE@ AND @RESOLVED@
                """, scope), bind(scope, period));
    }

    // ---- daily series (sparse: days without events are filled in by MetricMath) -------------------

    Map<LocalDate, Long> createdPerDay(Scope scope, Period period) {
        return perDay(build("""
                SELECT CAST(t.created_at AT TIME ZONE 'UTC' AS date) AS day, COUNT(*) AS n
                  FROM tickets t WHERE @SCOPE@ AND @CREATED@ GROUP BY 1
                """, scope), bind(scope, period));
    }

    Map<LocalDate, Long> resolvedPerDay(Scope scope, Period period) {
        return perDay(build("""
                SELECT CAST(t.resolved_at AT TIME ZONE 'UTC' AS date) AS day, COUNT(*) AS n
                  FROM tickets t WHERE @SCOPE@ AND @RESOLVED@ GROUP BY 1
                """, scope), bind(scope, period));
    }

    Map<LocalDate, Long> slaMetPerDay(Scope scope, Period period) {
        return perDay(build("""
                SELECT CAST(s.res_met_at AT TIME ZONE 'UTC' AS date) AS day, COUNT(*) AS n
                  FROM ticket_sla s JOIN tickets t ON t.id = s.ticket_id
                 WHERE @SCOPE@ AND s.res_met_at >= :start AND s.res_met_at < :end GROUP BY 1
                """, scope), bind(scope, period));
    }

    Map<LocalDate, Long> slaBreachedPerDay(Scope scope, Period period) {
        return perDay(build("""
                SELECT CAST(s.res_breached_at AT TIME ZONE 'UTC' AS date) AS day, COUNT(*) AS n
                  FROM ticket_sla s JOIN tickets t ON t.id = s.ticket_id
                 WHERE @SCOPE@ AND s.res_breached_at >= :start AND s.res_breached_at < :end GROUP BY 1
                """, scope), bind(scope, period));
    }

    // ---- distributions ---------------------------------------------------------------------------

    /** Open tickets by status (workflow order, every open status present). */
    List<LabelCount> openByStatus(Scope scope) {
        return MetricMath.ordered(counts(build(
                "SELECT t.status AS label, COUNT(*) AS n FROM tickets t WHERE @SCOPE@ AND @OPEN@ GROUP BY 1", scope),
                bind(scope, null)), OPEN_STATUS_ORDER);
    }

    /** Tickets created in the period, by their current status. */
    List<LabelCount> createdByStatus(Scope scope, Period period) {
        return MetricMath.ordered(counts(build(
                "SELECT t.status AS label, COUNT(*) AS n FROM tickets t WHERE @SCOPE@ AND @CREATED@ GROUP BY 1", scope),
                bind(scope, period)), STATUS_ORDER);
    }

    List<LabelCount> createdByPriority(Scope scope, Period period) {
        return MetricMath.ordered(counts(build(
                "SELECT t.priority AS label, COUNT(*) AS n FROM tickets t WHERE @SCOPE@ AND @CREATED@ GROUP BY 1", scope),
                bind(scope, period)), PRIORITY_ORDER);
    }

    List<LabelCount> createdByCategory(Scope scope, Period period, int limit) {
        Map<String, Object> params = bind(scope, period);
        params.put("limit", limit);
        return jdbc.sql(build("""
                SELECT c.name AS label, COUNT(*) AS n
                  FROM tickets t JOIN ticket_categories c ON c.id = t.category_id
                 WHERE @SCOPE@ AND @CREATED@
                 GROUP BY c.id, c.name
                 ORDER BY n DESC, c.name
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> new LabelCount(rs.getString("label"), rs.getLong("n")))
                .list();
    }

    /**
     * Words that recur in the titles of tickets created in the period: at least two tickets, at least three characters,
     * no stop words. A word counts once per ticket however often the title repeats it (a tsvector holds every lexeme
     * once). The titles are split by PostgreSQL's text-search parser with the {@code simple} configuration, which
     * lower-cases but neither stems nor drops words, so the words shown are the words people wrote. The stop-word test
     * is comparatively expensive and runs only on the few words that survive the count (the materialised CTE keeps the
     * planner from pushing it down onto every word of every title).
     */
    List<LabelCount> keywords(Scope scope, Period period, int limit) {
        Map<String, Object> params = bind(scope, period);
        params.put("limit", limit);
        return jdbc.sql(build("""
                WITH counted AS MATERIALIZED (
                    SELECT k.lexeme AS w, COUNT(*) AS n
                      FROM tickets t
                     CROSS JOIN LATERAL unnest(to_tsvector('simple', t.title)) AS k(lexeme, positions, weights)
                     WHERE @SCOPE@ AND @CREATED@ AND length(k.lexeme) > 2
                     GROUP BY k.lexeme
                    HAVING COUNT(*) >= 2)
                SELECT w AS label, n
                  FROM counted
                 WHERE length(to_tsvector('english', w)) > 0
                 ORDER BY n DESC, w
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> new LabelCount(rs.getString("label"), rs.getLong("n")))
                .list();
    }

    /**
     * Recurring words per category that no published knowledge-base article mentions: material for new articles.
     * A word is covered as soon as one published article (any audience) contains it.
     */
    List<com.opsdesk.analytics.api.InsightStats.KbGap> kbGaps(Scope scope, Period period, int minTickets, int limit) {
        Map<String, Object> params = bind(scope, period);
        params.put("minTickets", minTickets);
        params.put("limit", limit);
        return jdbc.sql(build("""
                WITH counted AS MATERIALIZED (
                    SELECT c.name AS category, g.w AS keyword, COUNT(*) AS n
                      FROM (SELECT t.category_id, k.lexeme AS w
                              FROM tickets t
                             CROSS JOIN LATERAL unnest(to_tsvector('simple', t.title)) AS k(lexeme, positions, weights)
                             WHERE @SCOPE@ AND @CREATED@ AND length(k.lexeme) > 2) g
                      JOIN ticket_categories c ON c.id = g.category_id
                     GROUP BY c.id, c.name, g.w
                    HAVING COUNT(*) >= :minTickets)
                SELECT category, keyword, n
                  FROM counted
                 WHERE length(to_tsvector('english', keyword)) > 0
                   AND NOT EXISTS (SELECT 1 FROM knowledge_articles a
                                    WHERE a.status = 'PUBLISHED'
                                      AND a.search_vector @@ plainto_tsquery('english', keyword))
                 ORDER BY n DESC, category, keyword
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> new com.opsdesk.analytics.api.InsightStats.KbGap(rs.getString("category"),
                        rs.getString("keyword"), rs.getLong("n")))
                .list();
    }

    // ---- people ----------------------------------------------------------------------------------

    List<AgentWorkload> workloadByAgent(Scope scope, int limit) {
        Map<String, Object> params = bind(scope, null);
        params.put("limit", limit);
        return jdbc.sql(build("""
                SELECT u.id, u.display_name,
                       COUNT(*) AS open_count,
                       COUNT(*) FILTER (WHERE @AT_RISK@) AS at_risk_count,
                       COUNT(*) FILTER (WHERE @OVERDUE@) AS overdue_count
                  FROM tickets t
                  LEFT JOIN ticket_sla s ON s.ticket_id = t.id
                  JOIN users u ON u.id = t.assignee_id
                 WHERE @SCOPE@ AND @OPEN@
                 GROUP BY u.id, u.display_name
                 ORDER BY open_count DESC, u.display_name, u.id
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> new AgentWorkload(Jdbc.uuid(rs, "id"), rs.getString("display_name"),
                        rs.getLong("open_count"), rs.getLong("at_risk_count"), rs.getLong("overdue_count")))
                .list();
    }

    /**
     * Per assignee: tickets they have open now and tickets they resolved in the period. A ticket is credited to the
     * person it is assigned to at the time of the query.
     */
    List<AgentPerformance> agentPerformance(Scope scope, Period period, int limit) {
        Map<String, Object> params = bind(scope, period);
        params.put("limit", limit);
        return jdbc.sql(build("""
                SELECT u.id, u.display_name,
                       COUNT(*) FILTER (WHERE @OPEN@) AS open_count,
                       COUNT(*) FILTER (WHERE @RESOLVED@) AS resolved_count,
                       AVG(EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 60.0) FILTER (WHERE @RESOLVED@) AS avg_resolution
                  FROM tickets t
                  JOIN users u ON u.id = t.assignee_id
                 WHERE @SCOPE@ AND (@OPEN@ OR @RESOLVED@)
                 GROUP BY u.id, u.display_name
                 ORDER BY resolved_count DESC, open_count DESC, u.display_name, u.id
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> new AgentPerformance(Jdbc.uuid(rs, "id"), rs.getString("display_name"),
                        rs.getLong("open_count"), rs.getLong("resolved_count"),
                        MetricMath.minutes(Jdbc.decimal(rs, "avg_resolution"))))
                .list();
    }

    // ---- lists of tickets (ids only; summaries are assembled by the tickets module) ---------------

    /**
     * Open tickets that need someone to act, most urgent first: overdue, then at risk, then by priority and age.
     * Tickets waiting for the requester are left out, the next move is not the agent's.
     */
    List<UUID> attentionQueue(Scope scope, int limit) {
        Map<String, Object> params = bind(scope, null);
        params.put("limit", limit);
        return jdbc.sql(build("""
                SELECT t.id
                  @FROM@
                 WHERE @SCOPE@ AND @OPEN@ AND t.status <> 'WAITING_FOR_USER'
                 ORDER BY CASE WHEN @OVERDUE@ THEN 0 WHEN @AT_RISK@ THEN 1 ELSE 2 END,
                          @RANK@, t.created_at, t.id
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> Jdbc.uuid(rs, "id"))
                .list();
    }

    /** The most recently updated tickets of the scope. */
    List<UUID> recentTicketIds(Scope scope, int limit) {
        Map<String, Object> params = bind(scope, null);
        params.put("limit", limit);
        return jdbc.sql(build("""
                SELECT t.id FROM tickets t WHERE @SCOPE@ ORDER BY t.updated_at DESC, t.id LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> Jdbc.uuid(rs, "id"))
                .list();
    }

    /**
     * Newest events on the tickets of the scope. The requester of a ticket only ever sees its public events, so an
     * internal note never reaches a person through their own dashboard, even when they are staff.
     */
    List<ActivityItem> recentActivity(Scope scope, UUID viewerId, int limit) {
        Map<String, Object> params = bind(scope, null);
        params.put("viewer", viewerId);
        params.put("limit", limit);
        return jdbc.sql(build("""
                SELECT e.created_at, t.id AS ticket_id, t.ticket_number, e.summary
                  FROM ticket_events e JOIN tickets t ON t.id = e.ticket_id
                 WHERE @SCOPE@ AND (e.visibility = 'PUBLIC' OR t.requester_id <> :viewer)
                 ORDER BY e.created_at DESC, e.id DESC
                 LIMIT :limit
                """, scope)).params(params)
                .query((rs, n) -> new ActivityItem(Jdbc.instant(rs, "created_at"), Jdbc.uuid(rs, "ticket_id"),
                        rs.getString("ticket_number"), rs.getString("summary")))
                .list();
    }

    // ---- teams and organisation ------------------------------------------------------------------

    boolean teamExists(UUID teamId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM teams WHERE id = :id)").param("id", teamId)
                .query(Boolean.class).single();
    }

    /** The given teams (inactive ones too), or every active team when {@code idsOrNull} is null; by name. */
    List<TeamRef> teams(Collection<UUID> idsOrNull) {
        if (idsOrNull == null) {
            return jdbc.sql("SELECT id, name FROM teams WHERE active ORDER BY lower(name), id")
                    .query((rs, n) -> new TeamRef(Jdbc.uuid(rs, "id"), rs.getString("name")))
                    .list();
        }
        if (Jdbc.isEmpty(idsOrNull)) {
            return List.of();
        }
        return jdbc.sql("SELECT id, name FROM teams WHERE id IN (:ids) ORDER BY lower(name), id")
                .param("ids", idsOrNull)
                .query((rs, n) -> new TeamRef(Jdbc.uuid(rs, "id"), rs.getString("name")))
                .list();
    }

    long activeUsers() {
        return jdbc.sql("SELECT COUNT(*) FROM users WHERE status = 'ACTIVE'").query(Long.class).single();
    }

    long activeTeams() {
        return jdbc.sql("SELECT COUNT(*) FROM teams WHERE active").query(Long.class).single();
    }

    // ---- plumbing --------------------------------------------------------------------------------

    private static String build(String template, Scope scope) {
        return template
                .replace("@FROM@", FROM)
                .replace("@SCOPE@", scope.sql())
                .replace("@OPEN@", OPEN)
                .replace("@OVERDUE@", OVERDUE)
                .replace("@AT_RISK@", AT_RISK)
                .replace("@CREATED@", CREATED_IN_PERIOD)
                .replace("@RESOLVED@", RESOLVED_IN_PERIOD)
                .replace("@RANK@", TicketSql.PRIORITY_RANK);
    }

    /** A mutable copy of the scope's parameters plus the period bounds (when there is a period). */
    private static Map<String, Object> bind(Scope scope, Period period) {
        Map<String, Object> params = new HashMap<>(scope.params());
        if (period != null) {
            params.put("start", Jdbc.ts(period.start()));
            params.put("end", Jdbc.ts(period.endExclusive()));
        }
        return params;
    }

    private Double scalar(String sql, Map<String, Object> params) {
        List<Double> rows = jdbc.sql(sql).params(params).query((rs, n) -> MetricMath.minutes(Jdbc.decimal(rs, "v"))).list();
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<LocalDate, Long> perDay(String sql, Map<String, Object> params) {
        Map<LocalDate, Long> result = new LinkedHashMap<>();
        jdbc.sql(sql).params(params).query((rs, n) -> {
            result.put(rs.getObject("day", LocalDate.class), rs.getLong("n"));
            return null;
        }).list();
        return result;
    }

    private Map<String, Long> counts(String sql, Map<String, Object> params) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.sql(sql).params(params).query((rs, n) -> {
            result.put(rs.getString("label"), rs.getLong("n"));
            return null;
        }).list();
        return result;
    }
}
