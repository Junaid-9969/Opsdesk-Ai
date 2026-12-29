package com.opsdesk.tickets.job;

import com.opsdesk.jobs.JobRunner;
import com.opsdesk.tickets.service.AutoCloseService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the automatic closing of resolved tickets on {@code opsdesk.scheduling.auto-close-cron}. */
@Component
@ConditionalOnProperty(name = "opsdesk.scheduling.enabled", havingValue = "true")
public class AutoCloseJob {

    private final JobRunner jobRunner;
    private final AutoCloseService service;

    public AutoCloseJob(JobRunner jobRunner, AutoCloseService service) {
        this.jobRunner = jobRunner;
        this.service = service;
    }

    @Scheduled(cron = "${opsdesk.scheduling.auto-close-cron}")
    public void run() {
        jobRunner.run("ticket-auto-close", service::closeDue);
    }
}
