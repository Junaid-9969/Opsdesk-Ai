package com.opsdesk.sla.service;

import com.opsdesk.sla.calc.SlaClockPlanner;
import com.opsdesk.sla.calc.SlaClockPlanner.Clock;
import com.opsdesk.sla.calc.SlaClockPlanner.Notice;
import com.opsdesk.sla.calc.SlaClockPlanner.Result;
import com.opsdesk.sla.calc.SlaClockPlanner.Terms;
import com.opsdesk.sla.calc.SlaRow;
import com.opsdesk.sla.calc.WorkSchedule;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.TicketEventType;
import com.opsdesk.tickets.event.TicketCommentAddedEvent;
import com.opsdesk.tickets.event.TicketCreatedEvent;
import com.opsdesk.tickets.event.TicketPriorityChangedEvent;
import com.opsdesk.tickets.event.TicketRef;
import com.opsdesk.tickets.event.TicketSlaEvent;
import com.opsdesk.tickets.event.TicketStatusChangedEvent;
import com.opsdesk.tickets.history.TicketEventRecorder;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Connects the pure clock planner to the database and to the rest of the application. Every method runs in the
 * transaction of the ticket change that triggered it, so a ticket and its clocks always change together.
 */
@Service
@Transactional
public class SlaEngine {

    private static final Logger log = LoggerFactory.getLogger(SlaEngine.class);

    /** SLA history entries are written a moment after the ticket's own entry of the same change, so they sort after it. */
    private static final long AFTER_MICROS = 100;

    private final SlaRowRepository rows;
    private final SlaLookup lookup;
    private final TicketEventRecorder recorder;
    private final ApplicationEventPublisher publisher;
    private final JdbcClient jdbc;

    public SlaEngine(SlaRowRepository rows, SlaLookup lookup, TicketEventRecorder recorder,
                     ApplicationEventPublisher publisher, JdbcClient jdbc) {
        this.rows = rows;
        this.lookup = lookup;
        this.recorder = recorder;
        this.publisher = publisher;
        this.jdbc = jdbc;
    }

    /** A ticket without its clocks is a bug, so unlike the other reactions this one is allowed to fail the creation. */
    public void ticketCreated(TicketCreatedEvent event) {
        Terms terms = lookup.activeTerms(event.ticketType(), event.priority()).orElse(null);
        WorkSchedule schedule = terms == null ? null : lookup.schedule(terms.calendarId());
        SlaRow row = SlaClockPlanner.create(event.ticket().id(), terms, event.occurredAt(), schedule);
        rows.insert(row, event.occurredAt());
        if (terms == null) {
            log.info("No active SLA policy for {} / {}: ticket {} has no SLA clocks", event.ticketType(),
                    event.priority(), event.ticket().number());
        }
    }

    public void statusChanged(TicketStatusChangedEvent event) {
        with(event.ticket().id(), row -> {
            WorkSchedule schedule = lookup.schedule(row.calendarId);
            apply(event.ticket(), row,
                    SlaClockPlanner.statusChanged(row, event.from(), event.to(), event.occurredAt(), schedule),
                    event.occurredAt());
        });
    }

    public void priorityChanged(TicketPriorityChangedEvent event) {
        with(event.ticket().id(), row -> {
            Terms terms = lookup.activeTerms(event.ticketType(), event.to()).orElse(null);
            WorkSchedule oldSchedule = lookup.schedule(row.calendarId);
            WorkSchedule newSchedule = terms == null ? oldSchedule : lookup.schedule(terms.calendarId());
            Instant createdAt = jdbc.sql("SELECT created_at FROM tickets WHERE id = :id")
                    .param("id", event.ticket().id())
                    .query(java.time.OffsetDateTime.class)
                    .single()
                    .toInstant();
            apply(event.ticket(), row,
                    SlaClockPlanner.reprioritised(row, terms, createdAt, event.occurredAt(), oldSchedule, newSchedule),
                    event.occurredAt());
        });
    }

    public void commentAdded(TicketCommentAddedEvent event) {
        if (!event.firstStaffResponse()) {
            return;
        }
        with(event.ticket().id(), row -> apply(event.ticket(), row,
                SlaClockPlanner.firstStaffResponse(row, event.occurredAt()), event.occurredAt()));
    }

    // ---- shared -------------------------------------------------------------------------------

    private void with(UUID ticketId, java.util.function.Consumer<SlaRow> action) {
        Optional<SlaRow> row = rows.find(ticketId, true);
        if (row.isEmpty()) {
            log.warn("Ticket {} has no SLA row; its clocks cannot be updated", ticketId);
            return;
        }
        action.accept(row.get());
    }

    private void apply(TicketRef ticket, SlaRow before, Result result, Instant at) {
        if (!before.sameAs(result.row())) {
            rows.update(result.row(), at);
        }
        int offset = 1;
        for (Notice notice : result.notices()) {
            Instant entryAt = at.plus(AFTER_MICROS * offset++, ChronoUnit.MICROS);
            record(ticket, notice, entryAt);
            if (notice.kind() == SlaClockPlanner.NoticeKind.BREACHED) {
                publisher.publishEvent(new TicketSlaEvent(ticket, at, TicketSlaEvent.Kind.BREACHED,
                        notice.clock() == Clock.FIRST_RESPONSE ? TicketSlaEvent.Clock.FIRST_RESPONSE
                                : TicketSlaEvent.Clock.RESOLUTION, notice.dueAt()));
            }
        }
    }

    private void record(TicketRef ticket, Notice notice, Instant at) {
        String clock = notice.clock() == Clock.FIRST_RESPONSE ? "First response" : "Resolution";
        TicketEventType type;
        String summary;
        switch (notice.kind()) {
            case BREACHED -> {
                type = TicketEventType.SLA_BREACHED;
                summary = clock + " target missed";
            }
            case PAUSED -> {
                type = TicketEventType.SLA_PAUSED;
                summary = "Resolution clock paused while waiting for the requester";
            }
            default -> {
                type = TicketEventType.SLA_RESUMED;
                summary = "Resolution clock resumed";
            }
        }
        Map<String, String> details = new LinkedHashMap<>();
        details.put("clock", notice.clock().name());
        if (notice.dueAt() != null) {
            details.put("dueAt", notice.dueAt().toString());
        }
        recorder.record(ticket.id(), ticket.number(), type, null, CommentVisibility.INTERNAL, summary, details, at);
    }
}
