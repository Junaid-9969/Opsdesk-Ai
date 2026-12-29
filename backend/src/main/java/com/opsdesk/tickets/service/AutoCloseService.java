package com.opsdesk.tickets.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.jobs.JobRunner;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingKeys;
import com.opsdesk.tickets.domain.Ticket;
import com.opsdesk.tickets.domain.TicketEventType;
import com.opsdesk.tickets.domain.TicketRepository;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.event.TicketRef;
import com.opsdesk.tickets.event.TicketStatusChangedEvent;
import com.opsdesk.tickets.history.TicketEventRecorder;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Closes tickets that were resolved and then left alone: when the requester neither confirmed nor reopened the ticket
 * within {@code workflow.auto_close_after_days}, the resolution stands. Each ticket is closed in its own transaction, so
 * a failure (or a requester reopening at the same moment) affects only that ticket.
 */
@Service
public class AutoCloseService {

    private static final Logger log = LoggerFactory.getLogger(AutoCloseService.class);
    /** Per run; a backlog is worked off over the next runs. */
    static final int BATCH_SIZE = 200;

    private final JdbcClient jdbc;
    private final TicketRepository tickets;
    private final TicketEventRecorder history;
    private final AppSettingsService settings;
    private final JobRunner jobRunner;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    public AutoCloseService(JdbcClient jdbc, TicketRepository tickets, TicketEventRecorder history,
                            AppSettingsService settings, JobRunner jobRunner, ApplicationEventPublisher publisher,
                            Clock clock) {
        this.jdbc = jdbc;
        this.tickets = tickets;
        this.history = history;
        this.settings = settings;
        this.jobRunner = jobRunner;
        this.publisher = publisher;
        this.clock = clock;
    }

    /** @return the number of tickets closed by this call; 0 when automatic closing is switched off (days = 0) */
    public int closeDue() {
        int days = settings.getInt(SettingKeys.AUTO_CLOSE_AFTER_DAYS);
        if (days <= 0) {
            return 0;
        }
        Instant now = clock.instant();
        List<UUID> due = jdbc.sql("""
                        SELECT id FROM tickets
                         WHERE status = 'RESOLVED' AND resolved_at < :cutoff
                         ORDER BY resolved_at
                         LIMIT :limit
                        """)
                .param("cutoff", Jdbc.ts(TicketRules.autoCloseCutoff(now, days)))
                .param("limit", BATCH_SIZE)
                .query(UUID.class)
                .list();
        int closed = 0;
        for (UUID id : due) {
            try {
                if (Boolean.TRUE.equals(jobRunner.inNewTransaction(() -> closeOne(id, now, days)))) {
                    closed++;
                }
            } catch (OptimisticLockingFailureException e) {
                log.info("Ticket {} changed while it was being closed automatically; skipped", id);
            }
        }
        if (closed > 0) {
            log.info("Closed {} resolved ticket(s) automatically after {} day(s)", closed, days);
        }
        return closed;
    }

    private boolean closeOne(UUID id, Instant now, int days) {
        Optional<Ticket> found = tickets.findById(id).filter(ticket -> ticket.getStatus() == TicketStatus.RESOLVED);
        if (found.isEmpty()) {
            return false;
        }
        Ticket ticket = found.get();
        ticket.applyStatus(TicketStatus.CLOSED, now);
        tickets.saveAndFlush(ticket);
        history.record(id, ticket.getTicketNumber(), TicketEventType.AUTO_CLOSED, null,
                "Closed automatically after " + days + " day(s) without a reply",
                Map.of("from", TicketStatus.RESOLVED.name(), "to", TicketStatus.CLOSED.name(),
                        "afterDays", String.valueOf(days)),
                now);
        publisher.publishEvent(new TicketStatusChangedEvent(TicketRef.of(ticket), null, now, TicketStatus.RESOLVED,
                TicketStatus.CLOSED, true));
        return true;
    }
}
