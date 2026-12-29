package com.opsdesk.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Switches on {@code @Scheduled} methods (SLA check, auto-close, housekeeping). Tests set
 * {@code opsdesk.scheduling.enabled=false}; a deployment can do the same on instances that should
 * not run background jobs. Jobs are additionally protected by a PostgreSQL advisory lock
 * (see {@link com.opsdesk.jobs.JobRunner}), so several enabled instances never run one job twice.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "opsdesk.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {}
