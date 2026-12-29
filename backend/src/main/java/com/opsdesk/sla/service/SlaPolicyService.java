package com.opsdesk.sla.service;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.sla.dto.SlaPolicyDto;
import com.opsdesk.sla.dto.SlaPolicyUpsertRequest;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketType;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * SLA policies. Editing a policy never changes tickets that already took it over: each ticket keeps its own snapshot of
 * name, targets and calendar, and its deadlines are stored instants.
 */
@Service
public class SlaPolicyService {

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    public SlaPolicyService(JdbcClient jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<SlaPolicyDto> list() {
        return jdbc.sql(select() + """
                         ORDER BY p.ticket_type,
                                  CASE p.priority WHEN 'CRITICAL' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END,
                                  p.active DESC, lower(p.name)
                        """)
                .query((rs, n) -> map(rs))
                .list();
    }

    @Transactional
    public SlaPolicyDto create(SlaPolicyUpsertRequest request) {
        UUID id = UUID.randomUUID();
        String name = SlaPolicyValidator.validate(request.name(), request.firstResponseMinutes(),
                request.resolutionMinutes(), request.escalationThresholdPercent());
        check(id, name, request);
        try {
            jdbc.sql("""
                            INSERT INTO sla_policies (id, name, ticket_type, priority, business_calendar_id,
                                first_response_minutes, resolution_minutes, escalation_threshold_percent, active,
                                created_at, updated_at)
                            VALUES (:id, :name, :type, :priority, :calendar, :fr, :res, :threshold, :active, :now, :now)
                            """)
                    .params(values(id, name, request))
                    .update();
        } catch (DataIntegrityViolationException ex) {
            throw conflict(request);
        }
        SlaPolicyDto created = get(id);
        audit.record(AuditAction.SLA_POLICY_CREATED, AuditEntityType.SLA_POLICY, id,
                "SLA policy '" + name + "' created", describe(created));
        return created;
    }

    @Transactional
    public SlaPolicyDto update(UUID id, SlaPolicyUpsertRequest request) {
        SlaPolicyDto before = find(id);
        String name = SlaPolicyValidator.validate(request.name(), request.firstResponseMinutes(),
                request.resolutionMinutes(), request.escalationThresholdPercent());
        check(id, name, request);
        try {
            jdbc.sql("""
                            UPDATE sla_policies SET name = :name, ticket_type = :type, priority = :priority,
                                business_calendar_id = :calendar, first_response_minutes = :fr, resolution_minutes = :res,
                                escalation_threshold_percent = :threshold, active = :active, updated_at = :now,
                                version = version + 1
                             WHERE id = :id
                            """)
                    .params(values(id, name, request))
                    .update();
        } catch (DataIntegrityViolationException ex) {
            throw conflict(request);
        }
        SlaPolicyDto after = get(id);
        Map<String, String> changes = new LinkedHashMap<>();
        Map<String, String> was = describe(before);
        describe(after).forEach((key, value) -> {
            if (!Objects.equals(was.get(key), value)) {
                changes.put(key, was.get(key) + " -> " + value);
            }
        });
        if (!changes.isEmpty()) {
            audit.record(AuditAction.SLA_POLICY_UPDATED, AuditEntityType.SLA_POLICY, id,
                    "SLA policy '" + name + "' updated", changes);
        }
        return after;
    }

    // ---- helpers ------------------------------------------------------------------------------

    /** Checks that need the database: unique name, existing calendar, one active policy per type and priority. */
    private void check(UUID self, String name, SlaPolicyUpsertRequest request) {
        boolean nameTaken = jdbc.sql("SELECT EXISTS (SELECT 1 FROM sla_policies WHERE lower(name) = lower(:name) AND id <> :self)")
                .param("name", name)
                .param("self", self)
                .query(Boolean.class)
                .single();
        if (nameTaken) {
            throw ApiException.validation("name", "A policy with this name already exists.");
        }
        if (request.businessCalendarId() != null) {
            boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM business_calendars WHERE id = :id)")
                    .param("id", request.businessCalendarId())
                    .query(Boolean.class)
                    .single();
            if (!exists) {
                throw ApiException.validation("businessCalendarId", "The calendar does not exist.");
            }
        }
        if (request.active()) {
            List<String> others = jdbc.sql("""
                            SELECT name FROM sla_policies
                             WHERE ticket_type = :type AND priority = :priority AND active AND id <> :self
                            """)
                    .param("type", request.ticketType().name())
                    .param("priority", request.priority().name())
                    .param("self", self)
                    .query(String.class)
                    .list();
            if (!others.isEmpty()) {
                throw ApiException.conflict("The policy '" + others.get(0) + "' is already active for "
                        + SlaPolicyValidator.describe(request.ticketType().name(), request.priority().name())
                        + ". Deactivate it first, or save this one as inactive.");
            }
        }
    }

    private static ApiException conflict(SlaPolicyUpsertRequest request) {
        // the partial unique index is the safety net when two administrators save at the same moment
        return ApiException.conflict("Another policy became active for "
                + SlaPolicyValidator.describe(request.ticketType().name(), request.priority().name())
                + " at the same time. Reload and try again.");
    }

    private Map<String, Object> values(UUID id, String name, SlaPolicyUpsertRequest r) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("id", id);
        p.put("name", name);
        p.put("type", r.ticketType().name());
        p.put("priority", r.priority().name());
        p.put("calendar", r.businessCalendarId());
        p.put("fr", r.firstResponseMinutes());
        p.put("res", r.resolutionMinutes());
        p.put("threshold", r.escalationThresholdPercent());
        p.put("active", r.active());
        p.put("now", Jdbc.ts(clock.instant()));
        return p;
    }

    private static Map<String, String> describe(SlaPolicyDto p) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("name", p.name());
        map.put("ticketType", p.ticketType().name());
        map.put("priority", p.priority().name());
        map.put("calendar", p.businessCalendarName() == null ? "24x7" : p.businessCalendarName());
        map.put("firstResponseMinutes", String.valueOf(p.firstResponseMinutes()));
        map.put("resolutionMinutes", String.valueOf(p.resolutionMinutes()));
        map.put("escalationThresholdPercent", String.valueOf(p.escalationThresholdPercent()));
        map.put("active", String.valueOf(p.active()));
        return map;
    }

    private SlaPolicyDto find(UUID id) {
        return jdbc.sql(select() + " WHERE p.id = :id").param("id", id).query((rs, n) -> map(rs)).optional()
                .orElseThrow(() -> ApiException.notFound("SLA policy"));
    }

    private SlaPolicyDto get(UUID id) {
        return jdbc.sql(select() + " WHERE p.id = :id").param("id", id).query((rs, n) -> map(rs)).single();
    }

    private static String select() {
        return """
                SELECT p.id, p.name, p.ticket_type, p.priority, p.business_calendar_id, c.name AS calendar_name,
                       p.first_response_minutes, p.resolution_minutes, p.escalation_threshold_percent, p.active
                  FROM sla_policies p LEFT JOIN business_calendars c ON c.id = p.business_calendar_id
                """;
    }

    private static SlaPolicyDto map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new SlaPolicyDto(Jdbc.uuid(rs, "id"), rs.getString("name"), Jdbc.enumValue(rs, "ticket_type", TicketType.class),
                Jdbc.enumValue(rs, "priority", Priority.class), Jdbc.uuid(rs, "business_calendar_id"),
                rs.getString("calendar_name"), rs.getInt("first_response_minutes"), rs.getInt("resolution_minutes"),
                rs.getInt("escalation_threshold_percent"), rs.getBoolean("active"));
    }
}
