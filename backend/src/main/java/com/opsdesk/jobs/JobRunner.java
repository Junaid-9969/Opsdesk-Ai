package com.opsdesk.jobs;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.Texts;
import com.opsdesk.common.web.CorrelationIdFilter;
import java.time.Clock;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs scheduled jobs safely.
 *
 * <ul>
 *   <li><b>One at a time across all instances:</b> a PostgreSQL advisory lock named after the job is taken for the
 *       duration of the run. An instance that does not get the lock skips the run, so enabling the scheduler on several
 *       backend instances never executes a job twice at once.
 *   <li><b>Failures are contained:</b> an exception is logged and recorded in {@code scheduler_state.last_error}; it
 *       never escapes to the scheduler thread and the next run simply tries again.
 *   <li><b>Retry-safe work:</b> the job body should process items with {@link #inNewTransaction}, one transaction per
 *       item, and every item must be safe to process again (guarded by a state column or a unique key), so a crash in
 *       the middle loses nothing and repeats nothing.
 *   <li><b>Visible:</b> {@code last_run_at}, {@code last_success_at} and {@code last_error} feed the system-status page.
 * </ul>
 */
@Component
public class JobRunner {

    private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

    private final TransactionTemplate lockTransaction;
    private final TransactionTemplate independentTransaction;
    private final JdbcClient jdbc;
    private final Clock clock;

    public JobRunner(PlatformTransactionManager transactionManager, JdbcClient jdbc, Clock clock) {
        this.lockTransaction = new TransactionTemplate(transactionManager);
        this.independentTransaction = new TransactionTemplate(transactionManager);
        this.independentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /**
     * Runs {@code body} if no other instance is running the same job.
     *
     * @return true when this instance ran the job to completion, false when it was skipped or failed
     */
    public boolean run(String jobName, Runnable body) {
        try (CorrelationIdFilter.JobContext ignored = CorrelationIdFilter.startJobContext(jobName)) {
            try {
                Boolean ran = lockTransaction.execute(status -> {
                    boolean locked = Boolean.TRUE.equals(jdbc
                            .sql("SELECT pg_try_advisory_xact_lock(hashtextextended(:name, 0))")
                            .param("name", "opsdesk-job:" + jobName)
                            .query(Boolean.class)
                            .single());
                    if (!locked) {
                        log.debug("Job {} is already running on another instance; skipping", jobName);
                        return false;
                    }
                    body.run();
                    return true;
                });
                if (Boolean.TRUE.equals(ran)) {
                    record(jobName, null);
                    return true;
                }
                return false;
            } catch (RuntimeException ex) {
                log.error("Job {} failed", jobName, ex);
                record(jobName, ex);
                return false;
            }
        }
    }

    /** Executes one unit of work in its own transaction, so a failure rolls back only that unit. */
    public <T> T inNewTransaction(Supplier<T> work) {
        return independentTransaction.execute(status -> work.get());
    }

    public void inNewTransaction(Runnable work) {
        independentTransaction.executeWithoutResult(status -> work.run());
    }

    private void record(String jobName, Exception failure) {
        try {
            independentTransaction.executeWithoutResult(status -> jdbc.sql("""
                            INSERT INTO scheduler_state (job_name, last_run_at, last_success_at, last_error)
                            VALUES (:job, :now, :success, :error)
                            ON CONFLICT (job_name) DO UPDATE
                               SET last_run_at = EXCLUDED.last_run_at,
                                   last_success_at = COALESCE(EXCLUDED.last_success_at, scheduler_state.last_success_at),
                                   last_error = EXCLUDED.last_error
                            """)
                    .param("job", jobName)
                    .param("now", Jdbc.ts(clock.instant()))
                    .param("success", failure == null ? Jdbc.ts(clock.instant()) : null)
                    .param("error", failure == null ? null : Texts.truncate(
                            failure.getClass().getSimpleName() + ": " + failure.getMessage(), 300))
                    .update());
        } catch (RuntimeException ex) {
            log.warn("Could not record the outcome of job {}", jobName, ex);
        }
    }
}
