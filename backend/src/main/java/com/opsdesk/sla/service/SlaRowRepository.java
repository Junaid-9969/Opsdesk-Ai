package com.opsdesk.sla.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.sla.api.SlaState;
import com.opsdesk.sla.calc.SlaRow;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads and writes {@code ticket_sla}. One row per ticket; the planner decides what a row looks like. */
@Repository
public class SlaRowRepository {

    private static final String COLUMNS = """
            ticket_id, policy_id, policy_name, calendar_id, escalation_threshold_percent,
            fr_target_minutes, fr_due_at, fr_warn_at, fr_state, fr_met_at, fr_breached_at, fr_warned_at,
            res_target_minutes, res_consumed_minutes, res_segment_started_at, res_due_at, res_warn_at, res_state,
            res_met_at, res_breached_at, res_warned_at, paused_at
            """;

    private final JdbcClient jdbc;

    public SlaRowRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @param lock take a row lock (FOR UPDATE) so that concurrent changes of one ticket's clocks queue up */
    public Optional<SlaRow> find(UUID ticketId, boolean lock) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM ticket_sla WHERE ticket_id = :id" + (lock ? " FOR UPDATE" : ""))
                .param("id", ticketId)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public void insert(SlaRow row, Instant now) {
        Map<String, Object> p = params(row, now);
        jdbc.sql("""
                        INSERT INTO ticket_sla (ticket_id, policy_id, policy_name, calendar_id, escalation_threshold_percent,
                            fr_target_minutes, fr_due_at, fr_warn_at, fr_state, fr_met_at, fr_breached_at, fr_warned_at,
                            res_target_minutes, res_consumed_minutes, res_segment_started_at, res_due_at, res_warn_at,
                            res_state, res_met_at, res_breached_at, res_warned_at, paused_at, updated_at)
                        VALUES (:ticketId, :policyId, :policyName, :calendarId, :threshold,
                            :frTarget, :frDue, :frWarn, :frState, :frMet, :frBreached, :frWarned,
                            :resTarget, :resConsumed, :resSegment, :resDue, :resWarn,
                            :resState, :resMet, :resBreached, :resWarned, :pausedAt, :now)
                        """)
                .params(p)
                .update();
    }

    public void update(SlaRow row, Instant now) {
        Map<String, Object> p = params(row, now);
        jdbc.sql("""
                        UPDATE ticket_sla SET policy_id = :policyId, policy_name = :policyName, calendar_id = :calendarId,
                            escalation_threshold_percent = :threshold,
                            fr_target_minutes = :frTarget, fr_due_at = :frDue, fr_warn_at = :frWarn, fr_state = :frState,
                            fr_met_at = :frMet, fr_breached_at = :frBreached, fr_warned_at = :frWarned,
                            res_target_minutes = :resTarget, res_consumed_minutes = :resConsumed,
                            res_segment_started_at = :resSegment, res_due_at = :resDue, res_warn_at = :resWarn,
                            res_state = :resState, res_met_at = :resMet, res_breached_at = :resBreached,
                            res_warned_at = :resWarned, paused_at = :pausedAt, updated_at = :now, version = version + 1
                         WHERE ticket_id = :ticketId
                        """)
                .params(p)
                .update();
    }

    private static Map<String, Object> params(SlaRow r, Instant now) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("ticketId", r.ticketId);
        p.put("policyId", r.policyId);
        p.put("policyName", r.policyName);
        p.put("calendarId", r.calendarId);
        p.put("threshold", r.thresholdPercent);
        p.put("frTarget", r.frTargetMinutes);
        p.put("frDue", Jdbc.ts(r.frDueAt));
        p.put("frWarn", Jdbc.ts(r.frWarnAt));
        p.put("frState", r.frState.name());
        p.put("frMet", Jdbc.ts(r.frMetAt));
        p.put("frBreached", Jdbc.ts(r.frBreachedAt));
        p.put("frWarned", Jdbc.ts(r.frWarnedAt));
        p.put("resTarget", r.resTargetMinutes);
        p.put("resConsumed", r.resConsumedMinutes);
        p.put("resSegment", Jdbc.ts(r.resSegmentStartedAt));
        p.put("resDue", Jdbc.ts(r.resDueAt));
        p.put("resWarn", Jdbc.ts(r.resWarnAt));
        p.put("resState", r.resState.name());
        p.put("resMet", Jdbc.ts(r.resMetAt));
        p.put("resBreached", Jdbc.ts(r.resBreachedAt));
        p.put("resWarned", Jdbc.ts(r.resWarnedAt));
        p.put("pausedAt", Jdbc.ts(r.pausedAt));
        p.put("now", Jdbc.ts(now));
        return p;
    }

    private static SlaRow map(ResultSet rs) throws SQLException {
        SlaRow r = new SlaRow();
        r.ticketId = Jdbc.uuid(rs, "ticket_id");
        r.policyId = Jdbc.uuid(rs, "policy_id");
        r.policyName = rs.getString("policy_name");
        r.calendarId = Jdbc.uuid(rs, "calendar_id");
        r.thresholdPercent = rs.getInt("escalation_threshold_percent");
        r.frTargetMinutes = Jdbc.integer(rs, "fr_target_minutes");
        r.frDueAt = Jdbc.instant(rs, "fr_due_at");
        r.frWarnAt = Jdbc.instant(rs, "fr_warn_at");
        r.frState = SlaState.valueOf(rs.getString("fr_state"));
        r.frMetAt = Jdbc.instant(rs, "fr_met_at");
        r.frBreachedAt = Jdbc.instant(rs, "fr_breached_at");
        r.frWarnedAt = Jdbc.instant(rs, "fr_warned_at");
        r.resTargetMinutes = Jdbc.integer(rs, "res_target_minutes");
        r.resConsumedMinutes = rs.getInt("res_consumed_minutes");
        r.resSegmentStartedAt = Jdbc.instant(rs, "res_segment_started_at");
        r.resDueAt = Jdbc.instant(rs, "res_due_at");
        r.resWarnAt = Jdbc.instant(rs, "res_warn_at");
        r.resState = SlaState.valueOf(rs.getString("res_state"));
        r.resMetAt = Jdbc.instant(rs, "res_met_at");
        r.resBreachedAt = Jdbc.instant(rs, "res_breached_at");
        r.resWarnedAt = Jdbc.instant(rs, "res_warned_at");
        r.pausedAt = Jdbc.instant(rs, "paused_at");
        return r;
    }
}
