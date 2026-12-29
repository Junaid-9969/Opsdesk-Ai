package com.opsdesk.sla.job;

import com.opsdesk.jobs.JobRunner;
import com.opsdesk.sla.service.SlaCheckService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs the SLA check every {@code opsdesk.scheduling.sla-check-delay} after the previous run has finished. */
@Component
@ConditionalOnProperty(name = "opsdesk.scheduling.enabled", havingValue = "true")
public class SlaCheckJob {

    /** The name under which the run is recorded (and shown on the system status page). */
    public static final String NAME = "sla-check";

    private final JobRunner jobRunner;
    private final SlaCheckService service;

    public SlaCheckJob(JobRunner jobRunner, SlaCheckService service) {
        this.jobRunner = jobRunner;
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${opsdesk.scheduling.sla-check-delay}", initialDelayString = "${opsdesk.scheduling.sla-check-delay}")
    public void run() {
        jobRunner.run(NAME, service::check);
    }
}
