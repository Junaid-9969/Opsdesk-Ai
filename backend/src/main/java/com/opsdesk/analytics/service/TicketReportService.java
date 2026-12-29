package com.opsdesk.analytics.service;

import com.opsdesk.analytics.service.AnalyticsScope.Scope;
import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.CsvWriter;
import com.opsdesk.security.AppUser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ticket report: one CSV row per ticket created in a date range, for the tickets the caller may analyse (a team
 * lead's own teams, or anything for an administrator). Figures that a spreadsheet user wants to pivot are columns, not
 * text; everything a person typed is neutralised against formula injection by {@link CsvWriter}.
 *
 * <p>Like the audit export, the work is split in two: {@link #prepare} validates, counts and writes the audit entry in
 * a transaction that commits before the first byte is sent, and {@link #write} then streams the rows in keyset pages, so
 * neither memory nor a database connection is held for as long as a slow download takes.
 */
@Service
public class TicketReportService {

    /** Above this many rows the caller must narrow the range or choose a team. */
    public static final int MAX_ROWS = 50_000;

    private static final int PAGE = 2_000;

    /** What {@link #prepare} decided. */
    public record Plan(Scope scope, ReportRange range, UUID teamId, long rows) {

        public String fileName() {
            return range.fileName();
        }
    }

    private static final String SELECT = """
            SELECT t.id, t.ticket_number, t.title, t.ticket_type, t.status, t.priority, c.name AS category,
                   tm.name AS team, ru.display_name AS requester, au.display_name AS assignee, t.created_at,
                   t.first_response_at, t.resolved_at, t.closed_at, t.reopen_count,
                   COALESCE(s.fr_state, 'NONE') AS fr_state, COALESCE(s.res_state, 'NONE') AS res_state
              FROM tickets t
              JOIN ticket_categories c ON c.id = t.category_id
              LEFT JOIN teams tm ON tm.id = t.team_id
              JOIN users ru ON ru.id = t.requester_id
              LEFT JOIN users au ON au.id = t.assignee_id
              LEFT JOIN ticket_sla s ON s.ticket_id = t.id
             WHERE %s AND t.created_at >= :start AND t.created_at < :end
            """;

    private final JdbcClient jdbc;
    private final TicketMetrics metrics;
    private final AuditService audit;
    private final Clock clock;

    public TicketReportService(JdbcClient jdbc, TicketMetrics metrics, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.metrics = metrics;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Validates the request, counts the rows and writes the audit entry of the export itself (so an export that is
     * cancelled half-way is still on record).
     */
    @Transactional
    public Plan prepare(AppUser viewer, LocalDate from, LocalDate to, UUID teamId) {
        UUID team = AnalyticsScope.resolveTeam(viewer, teamId, metrics::teamExists);
        ReportRange range = ReportRange.of(from, to, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
        Scope scope = team == null ? AnalyticsScope.organisation() : AnalyticsScope.team(team);

        Map<String, Object> params = new HashMap<>(scope.params());
        params.put("start", Jdbc.ts(range.start()));
        params.put("end", Jdbc.ts(range.endExclusive()));
        long rows = jdbc.sql("SELECT COUNT(*) FROM tickets t WHERE " + scope.sql()
                        + " AND t.created_at >= :start AND t.created_at < :end")
                .params(params).query(Long.class).single();
        if (rows > MAX_ROWS) {
            throw ApiException.businessRule("This report would contain " + rows + " tickets; the limit is " + MAX_ROWS
                    + ". Narrow the date range or choose a team.");
        }
        Map<String, String> details = new LinkedHashMap<>();
        details.put("from", range.from().toString());
        details.put("to", range.to().toString());
        details.put("rows", String.valueOf(rows));
        if (team != null) {
            details.put("teamId", team.toString());
        }
        audit.record(AuditAction.REPORT_EXPORTED, AuditEntityType.REPORT, null,
                "Ticket report exported (" + rows + " tickets, " + range.from() + " to " + range.to() + ")", details);
        return new Plan(scope, range, team, rows);
    }

    /** Writes the report, oldest ticket first, in pages of {@value #PAGE} rows. */
    public void write(Plan plan, Writer out) {
        try {
            out.write('﻿'); // lets Excel recognise UTF-8
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        CsvWriter csv = new CsvWriter(out);
        csv.writeRow("ticketNumber", "title", "type", "status", "priority", "category", "team", "requester", "assignee",
                "createdAt", "firstResponseAt", "resolvedAt", "closedAt", "reopenCount", "firstResponseMinutes",
                "resolutionMinutes", "firstResponseSla", "resolutionSla");
        Instant lastAt = null;
        UUID lastId = null;
        long written = 0;
        while (written < MAX_ROWS) {
            Map<String, Object> params = new HashMap<>(plan.scope().params());
            params.put("start", Jdbc.ts(plan.range().start()));
            params.put("end", Jdbc.ts(plan.range().endExclusive()));
            String sql = SELECT.formatted(plan.scope().sql());
            if (lastAt != null) {
                sql += " AND (t.created_at, t.id) > (:lastAt, :lastId)";
                params.put("lastAt", Jdbc.ts(lastAt));
                params.put("lastId", lastId);
            }
            params.put("limit", PAGE);
            List<Row> batch = jdbc.sql(sql + " ORDER BY t.created_at, t.id LIMIT :limit")
                    .params(params)
                    .query((rs, n) -> new Row(Jdbc.uuid(rs, "id"), rs.getString("ticket_number"), rs.getString("title"),
                            rs.getString("ticket_type"), rs.getString("status"), rs.getString("priority"),
                            rs.getString("category"), rs.getString("team"), rs.getString("requester"),
                            rs.getString("assignee"), Jdbc.instant(rs, "created_at"),
                            Jdbc.instant(rs, "first_response_at"), Jdbc.instant(rs, "resolved_at"),
                            Jdbc.instant(rs, "closed_at"), rs.getInt("reopen_count"), rs.getString("fr_state"),
                            rs.getString("res_state")))
                    .list();
            for (Row r : batch) {
                csv.writeRow(r.number, r.title, r.type, r.status, r.priority, r.category, r.team, r.requester,
                        r.assignee, r.createdAt, r.firstResponseAt, r.resolvedAt, r.closedAt, r.reopenCount,
                        minutes(r.createdAt, r.firstResponseAt), minutes(r.createdAt, r.resolvedAt), r.frState,
                        r.resState);
            }
            written += batch.size();
            if (batch.size() < PAGE) {
                break;
            }
            Row last = batch.get(batch.size() - 1);
            lastAt = last.createdAt;
            lastId = last.id;
        }
    }

    private static Long minutes(Instant from, Instant to) {
        return from == null || to == null ? null : Duration.between(from, to).toMinutes();
    }

    private record Row(UUID id, String number, String title, String type, String status, String priority,
                       String category, String team, String requester, String assignee, Instant createdAt,
                       Instant firstResponseAt, Instant resolvedAt, Instant closedAt, int reopenCount, String frState,
                       String resState) {}
}
