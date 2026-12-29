package com.opsdesk.sla.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.jobs.JobRunner;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.TicketEventType;
import com.opsdesk.tickets.event.TicketRef;
import com.opsdesk.tickets.event.TicketSlaEvent;
import com.opsdesk.tickets.history.TicketEventRecorder;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The scheduled SLA check: moves running clocks to AT_RISK when they cross their escalation threshold and to BREACHED
 * when they pass their deadline, and announces each of those transitions exactly once.
 *
 * <p>"Exactly once" comes from the update, not from the job: every transition is a single conditional
 * {@code UPDATE ... WHERE state IN (...) AND due/warn condition ... RETURNING}, so a row that was already moved by a
 * previous run, by another instance, or by a ticket change in between simply returns nothing and is skipped.
 */
@Service
public class SlaCheckService {

    private static final Logger log = LoggerFactory.getLogger(SlaCheckService.class);

    static final int BATCH = 200;
    static final int MAX_PASSES = 50;

    private final JdbcClient jdbc;
    private final JobRunner jobRunner;
    private final TicketEventRecorder recorder;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    public SlaCheckService(JdbcClient jdbc, JobRunner jobRunner, TicketEventRecorder recorder,
                           ApplicationEventPublisher publisher, Clock clock) {
        this.jdbc = jdbc;
        this.jobRunner = jobRunner;
        this.recorder = recorder;
        this.publisher = publisher;
        this.clock = clock;
    }

    /** @return the number of transitions made in this run */
    public int check() {
        Instant now = clock.instant();
        int total = 0;
        for (SlaCheck check : SlaCheck.values()) {
            total += run(check, now);
        }
        if (total > 0) {
            log.info("SLA check: {} clock transition(s)", total);
        }
        return total;
    }

    private int run(SlaCheck check, Instant now) {
        int made = 0;
        for (int pass = 0; pass < MAX_PASSES; pass++) {
            List<UUID> ids = jdbc.sql(check.candidatesSql())
                    .param("now", Jdbc.ts(now))
                    .param("limit", BATCH)
                    .query(UUID.class)
                    .list();
            int movedInPass = 0;
            for (UUID id : ids) {
                try {
                    if (Boolean.TRUE.equals(jobRunner.inNewTransaction(() -> transition(check, id, now)))) {
                        movedInPass++;
                    }
                } catch (RuntimeException ex) {
                    // one broken ticket must not stop the others; it is retried by the next run
                    log.error("SLA check failed for ticket {}", id, ex);
                }
            }
            made += movedInPass;
            if (ids.size() < BATCH || movedInPass == 0) {
                break;
            }
        }
        return made;
    }

    private Boolean transition(SlaCheck check, UUID ticketId, Instant now) {
        List<Instant> due = jdbc.sql(check.transitionSql())
                .param("id", ticketId)
                .param("now", Jdbc.ts(now))
                .query((rs, n) -> Jdbc.instant(rs, check.prefix + "_due_at"))
                .list();
        if (due.isEmpty()) {
            return false; // somebody else moved it first
        }
        TicketRef ref = jdbc.sql("""
                        SELECT id, ticket_number, title, requester_id, assignee_id, team_id FROM tickets WHERE id = :id
                        """)
                .param("id", ticketId)
                .query((rs, n) -> new TicketRef(Jdbc.uuid(rs, "id"), rs.getString("ticket_number"), rs.getString("title"),
                        Jdbc.uuid(rs, "requester_id"), Jdbc.uuid(rs, "assignee_id"), Jdbc.uuid(rs, "team_id")))
                .single();
        String clockName = check.clock == TicketSlaEvent.Clock.FIRST_RESPONSE ? "First response" : "Resolution";
        Map<String, String> details = new LinkedHashMap<>();
        details.put("clock", check.clock.name());
        details.put("dueAt", due.get(0).toString());
        if (check.warning()) {
            recorder.record(ref.id(), ref.number(), TicketEventType.SLA_WARNING, null, CommentVisibility.INTERNAL,
                    clockName + " target at risk", details, now);
        } else {
            recorder.record(ref.id(), ref.number(), TicketEventType.SLA_BREACHED, null, CommentVisibility.INTERNAL,
                    clockName + " target missed", details, now);
        }
        publisher.publishEvent(new TicketSlaEvent(ref, now, check.kind, check.clock, due.get(0)));
        return true;
    }
}
