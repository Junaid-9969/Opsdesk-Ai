package com.opsdesk.idempotency;

import com.opsdesk.jobs.HousekeepingTask;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Idempotency keys only need to outlive client retries; they are removed after 48 hours. */
@Component
class IdempotencyCleanup implements HousekeepingTask {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCleanup.class);
    private static final Duration RETENTION = Duration.ofHours(48);

    private final IdempotencyService idempotency;

    IdempotencyCleanup(IdempotencyService idempotency) {
        this.idempotency = idempotency;
    }

    @Override
    public String name() {
        return "idempotency-keys";
    }

    @Override
    public void run(Instant now) {
        int removed = idempotency.deleteOlderThan(now.minus(RETENTION));
        if (removed > 0) {
            log.info("Removed {} expired idempotency keys", removed);
        }
    }
}
