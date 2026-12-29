package com.opsdesk.notifications.service;

import com.opsdesk.common.jdbc.SavepointRunner;
import com.opsdesk.notifications.dto.NotificationSettingDto;
import com.opsdesk.notifications.plan.LiveUpdate;
import com.opsdesk.notifications.plan.NotificationPlanner;
import com.opsdesk.notifications.plan.People;
import com.opsdesk.notifications.plan.PlannedNotification;
import com.opsdesk.tickets.event.TicketDomainEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Turns every ticket event into notification rows, inside the transaction of the change that caused it, so the rows exist
 * if and only if the change does. A problem in here must never fail the ticket request: the work runs behind a JDBC
 * savepoint, and any failure is logged and swallowed. Pushes and e-mails are handled after commit by
 * {@link NotificationDelivery}.
 */
@Component
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final NotificationPeopleLoader loader;
    private final NotificationSettingsService settings;
    private final NotificationRepository repository;
    private final SavepointRunner savepoints;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    public NotificationDispatcher(NotificationPeopleLoader loader, NotificationSettingsService settings,
                                  NotificationRepository repository, SavepointRunner savepoints,
                                  ApplicationEventPublisher publisher, Clock clock) {
        this.loader = loader;
        this.settings = settings;
        this.repository = repository;
        this.savepoints = savepoints;
        this.publisher = publisher;
        this.clock = clock;
    }

    @EventListener
    public void onTicketEvent(TicketDomainEvent event) {
        NotificationsStored stored;
        try {
            stored = savepoints.run(() -> store(event));
        } catch (RuntimeException ex) {
            log.error("Notifications for {} on ticket {} could not be stored; the ticket change itself is not affected",
                    event.getClass().getSimpleName(), event.ticket().number(), ex);
            return;
        }
        if (stored != null) {
            publisher.publishEvent(stored);
        }
    }

    /** @return what to deliver after commit, or null when there is nothing to deliver */
    private NotificationsStored store(TicketDomainEvent event) {
        People people = loader.load(event);
        List<PlannedNotification> planned = NotificationPlanner.plan(event, people);
        Optional<LiveUpdate> live = NotificationPlanner.live(event, people);
        List<StoredNotification> stored = new ArrayList<>();
        if (!planned.isEmpty()) {
            var settingsByType = settings.byType();
            Instant now = clock.instant();
            for (PlannedNotification plan : planned) {
                NotificationSettingDto setting = settingsByType.get(plan.type());
                if (setting != null && !setting.inAppEnabled()) {
                    continue; // switched off by an administrator
                }
                StoredNotification row = new StoredNotification(UUID.randomUUID(), plan.userId(), plan.type(), plan.title(),
                        plan.body(), event.ticket().id(), event.ticket().number(), now,
                        setting != null && setting.emailEnabled());
                if (repository.insert(row, plan.dedupeKey())) { // false: this person already has this very notification
                    stored.add(row);
                }
            }
        }
        if (stored.isEmpty() && live.isEmpty()) {
            return null;
        }
        return new NotificationsStored(List.copyOf(stored), live.orElse(null));
    }
}
