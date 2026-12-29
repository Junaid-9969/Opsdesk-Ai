package com.opsdesk.admin.audit;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditEventDto;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.common.util.CsvWriter;
import com.opsdesk.common.util.FlatJson;
import com.opsdesk.common.web.PageParams;
import com.opsdesk.common.web.PageResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Search and export of the audit trail. Read-only: nothing here can change an audit row. */
@Service
public class AuditSearchService {

    private static final int EXPORT_PAGE = 2_000;

    private static final String SELECT = """
            SELECT a.id, a.occurred_at, a.actor_id, u.display_name AS actor_name,
                   COALESCE(a.actor_email, u.email) AS actor_email, a.action, a.entity_type, a.entity_id,
                   a.summary, a.details, a.correlation_id, a.client_ip
              FROM audit_events a LEFT JOIN users u ON u.id = a.actor_id
            """;

    private static final Map<String, String> SORT = Map.of("occurredAt", "a.occurred_at");

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    public AuditSearchService(JdbcClient jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    // ---- search -------------------------------------------------------------------------------

    /** Newest first. */
    @Transactional(readOnly = true)
    public PageResponse<AuditEventDto> search(AuditSearchParams p) {
        PageParams page = PageParams.parse(p.page(), p.size(), null, SORT, "occurredAt", false);
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(p);
        long total = jdbc.sql("SELECT count(*) FROM audit_events a" + filter.where())
                .params(filter.params()).query(Long.class).single();
        if (total == 0) {
            return PageResponse.empty(page.page(), page.size());
        }
        Map<String, Object> params = new HashMap<>(filter.params());
        params.put("limit", page.size());
        params.put("offset", page.offset());
        List<AuditEventDto> rows = jdbc.sql(SELECT + filter.where() + page.orderBy("a.id") + " LIMIT :limit OFFSET :offset")
                .params(params)
                .query((rs, n) -> map(rs))
                .list();
        return PageResponse.of(rows, page.page(), page.size(), total);
    }

    // ---- export -------------------------------------------------------------------------------

    /** What {@link #prepareExport} decided; the controller streams {@link #writeCsv} with it. */
    public record ExportPlan(AuditSearchQuery.Filter filter, AuditSearchQuery.ExportRange range, long rows) {

        public String fileName() {
            return "audit-events-" + range.from() + "_" + range.to() + ".csv";
        }
    }

    /**
     * Validates the request, counts the rows and writes the audit entry of the export itself. This runs in its own
     * transaction that commits before any byte is sent, so an export that is cancelled half-way is still on record.
     */
    @Transactional
    public ExportPlan prepareExport(AuditSearchParams requested) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        AuditSearchQuery.ExportRange range = AuditSearchQuery.exportRange(requested.from(), requested.to(), today);
        AuditSearchParams effective = requested.withRange(range.from(), range.to());
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(effective);
        long rows = jdbc.sql("SELECT count(*) FROM audit_events a" + filter.where())
                .params(filter.params()).query(Long.class).single();
        if (rows > AuditSearchQuery.MAX_EXPORT_ROWS) {
            throw ApiException.businessRule("This export would contain " + rows + " events; the limit is "
                    + AuditSearchQuery.MAX_EXPORT_ROWS + ". Narrow the date range or add a filter.");
        }
        Map<String, String> details = new LinkedHashMap<>();
        details.put("from", range.from().toString());
        details.put("to", range.to().toString());
        details.put("rows", String.valueOf(rows));
        putIfPresent(details, "actorId", effective.actorId() == null ? null : effective.actorId().toString());
        putIfPresent(details, "action", effective.action());
        putIfPresent(details, "entityType", effective.entityType());
        putIfPresent(details, "entityId", effective.entityId());
        putIfPresent(details, "q", effective.q());
        audit.record(AuditAction.AUDIT_EXPORTED, AuditEntityType.AUDIT, null,
                "Audit trail exported (" + rows + " events, " + range.from() + " to " + range.to() + ")", details);
        return new ExportPlan(filter, range, rows);
    }

    /**
     * Writes the export oldest first. Rows are read in keyset pages of {@value #EXPORT_PAGE}, each a short query, so
     * neither memory nor a database connection is held for as long as a slow download takes.
     */
    public void writeCsv(ExportPlan plan, Writer out) {
        try {
            out.write('﻿'); // lets Excel recognise UTF-8
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        CsvWriter csv = new CsvWriter(out);
        csv.writeRow("occurredAt", "actorName", "actorEmail", "action", "entityType", "entityId", "summary", "details",
                "correlationId", "clientIp");
        Instant lastAt = null;
        UUID lastId = null;
        long written = 0;
        while (written < AuditSearchQuery.MAX_EXPORT_ROWS) {
            Map<String, Object> params = new HashMap<>(plan.filter().params());
            String where = plan.filter().where();
            if (lastAt != null) {
                where = (where.isEmpty() ? " WHERE " : where + " AND ")
                        + "(a.occurred_at, a.id) > (:lastAt, :lastId)";
                params.put("lastAt", Jdbc.ts(lastAt));
                params.put("lastId", lastId);
            }
            params.put("limit", EXPORT_PAGE);
            List<AuditEventDto> batch = jdbc.sql(SELECT + where + " ORDER BY a.occurred_at ASC, a.id ASC LIMIT :limit")
                    .params(params)
                    .query((rs, n) -> map(rs))
                    .list();
            for (AuditEventDto event : batch) {
                csv.writeRow(event.occurredAt(), event.actor() == null ? null : event.actor().displayName(),
                        event.actor() == null ? null : event.actor().email(), event.action(), event.entityType(),
                        event.entityId(), event.summary(), flatten(event.details()), event.correlationId(),
                        event.clientIp());
            }
            written += batch.size();
            if (batch.size() < EXPORT_PAGE) {
                break;
            }
            AuditEventDto last = batch.get(batch.size() - 1);
            lastAt = last.occurredAt();
            lastId = last.id();
        }
    }

    // ---- helpers ------------------------------------------------------------------------------

    private static AuditEventDto map(java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID actorId = Jdbc.uuid(rs, "actor_id");
        UserRef actor = actorId == null ? null
                : new UserRef(actorId, rs.getString("actor_name"), rs.getString("actor_email"));
        return new AuditEventDto(Jdbc.uuid(rs, "id"), Jdbc.instant(rs, "occurred_at"), actor, rs.getString("action"),
                rs.getString("entity_type"), rs.getString("entity_id"), rs.getString("summary"),
                FlatJson.read(rs.getString("details")), rs.getString("correlation_id"), rs.getString("client_ip"));
    }

    private static String flatten(Map<String, String> details) {
        return details.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).collect(Collectors.joining("; "));
    }

    private static void putIfPresent(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }
}
