package com.opsdesk.notifications.service;

import com.opsdesk.jobs.HousekeepingTask;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Read notifications are kept for 90 days, any notification for 180 days. */
@Component
public class NotificationHousekeeping implements HousekeepingTask {

    static final Duration KEEP_READ = Duration.ofDays(90);
    static final Duration KEEP_ANY = Duration.ofDays(180);

    private static final Logger log = LoggerFactory.getLogger(NotificationHousekeeping.class);

    private final NotificationRepository repository;

    public NotificationHousekeeping(NotificationRepository repository) {
        this.repository = repository;
    }

    @Override
    public String name() {
        return "notifications";
    }

    @Override
    public void run(Instant now) {
        int deleted = repository.deleteOld(now.minus(KEEP_READ), now.minus(KEEP_ANY));
        if (deleted > 0) {
            log.info("Housekeeping removed {} old notification(s)", deleted);
        }
    }
}
