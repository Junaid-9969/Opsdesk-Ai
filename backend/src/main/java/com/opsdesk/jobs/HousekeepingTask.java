package com.opsdesk.jobs;

import java.time.Instant;

/**
 * A periodic clean-up (delete expired rows, trim old records). Any module can contribute one by exposing a bean that
 * implements this interface; {@link HousekeepingJob} runs all of them hourly, each in its own transaction, so one
 * failing task never blocks the others.
 */
public interface HousekeepingTask {

    /** Short name for the log, e.g. "idempotency-keys". */
    String name();

    /** Deletes what has expired as of {@code now}. Must be safe to run repeatedly. */
    void run(Instant now);
}
