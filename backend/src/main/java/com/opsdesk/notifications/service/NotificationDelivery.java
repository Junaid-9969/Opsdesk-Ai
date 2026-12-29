package com.opsdesk.notifications.service;

import com.opsdesk.notifications.mail.NotificationMailer;
import com.opsdesk.notifications.ws.WebSocketPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Side effects of stored notifications, run after the change committed: live pushes to open browser tabs and the e-mail
 * copy. Failures are logged; they never reach the code that caused the change.
 */
@Component
public class NotificationDelivery {

    private static final Logger log = LoggerFactory.getLogger(NotificationDelivery.class);

    private final NotificationRepository repository;
    private final WebSocketPublisher publisher;
    private final NotificationMailer mailer;

    public NotificationDelivery(NotificationRepository repository, WebSocketPublisher publisher, NotificationMailer mailer) {
        this.repository = repository;
        this.publisher = publisher;
        this.mailer = mailer;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void deliver(NotificationsStored stored) {
        try {
            for (StoredNotification notification : stored.notifications()) {
                publisher.pushNotification(notification.userId(), notification.toDto(), repository.count(notification.userId(), true));
            }
            if (stored.live() != null) {
                publisher.pushTicketUpdated(stored.live());
            }
        } catch (RuntimeException ex) {
            log.warn("Live push failed: {}", ex.toString());
        }
        try {
            mailer.deliver(stored.notifications().stream().filter(StoredNotification::emailWanted).toList());
        } catch (RuntimeException ex) {
            log.warn("E-mail hand-over failed: {}", ex.toString());
        }
    }
}
