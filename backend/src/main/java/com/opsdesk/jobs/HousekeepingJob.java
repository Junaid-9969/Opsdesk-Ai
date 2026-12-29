package com.opsdesk.jobs;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs every {@link HousekeepingTask} on the cron schedule {@code opsdesk.scheduling.housekeeping-cron}. */
@Component
public class HousekeepingJob {

    public static final String JOB_NAME = "housekeeping";
    private static final Logger log = LoggerFactory.getLogger(HousekeepingJob.class);

    private final JobRunner jobs;
    private final List<HousekeepingTask> tasks;
    private final Clock clock;

    public HousekeepingJob(JobRunner jobs, List<HousekeepingTask> tasks, Clock clock) {
        this.jobs = jobs;
        this.tasks = tasks;
        this.clock = clock;
    }

    @Scheduled(cron = "${opsdesk.scheduling.housekeeping-cron}")
    public void scheduled() {
        runOnce();
    }

    /** Also callable directly (tests, administrators). */
    public boolean runOnce() {
        return jobs.run(JOB_NAME, () -> {
            Instant now = clock.instant();
            for (HousekeepingTask task : tasks) {
                try {
                    jobs.inNewTransaction(() -> task.run(now));
                } catch (RuntimeException ex) {
                    log.error("Housekeeping task {} failed", task.name(), ex);
                }
            }
        });
    }
}
