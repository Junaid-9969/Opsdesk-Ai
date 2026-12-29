package com.opsdesk.admin.system;

import com.opsdesk.admin.api.SystemStatusDto;
import com.opsdesk.admin.api.SystemStatusProvider;
import com.opsdesk.ai.api.AiState;
import com.opsdesk.ai.api.AiStatusReader;
import com.opsdesk.ai.api.AiStatusSnapshot;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.config.OpsDeskProperties;
import com.opsdesk.notifications.api.WebSocketPresence;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Reads the state of the running system. Everything here is reported as it is: a database that does not answer is
 * DOWN, a mail server that is not configured is LOG_ONLY, an AI provider that is not configured is UNAVAILABLE. Optional
 * modules are looked up lazily, so the page also works while a module is not part of the build.
 */
@Service
public class SystemStatusProviderImpl implements SystemStatusProvider {

    /** Job names as registered with the job runner. */
    public static final String JOB_SLA_CHECK = "sla-check";

    public static final String JOB_AUTO_CLOSE = "ticket-auto-close";

    private static final Logger log = LoggerFactory.getLogger(SystemStatusProviderImpl.class);

    private final JdbcClient jdbc;
    private final OpsDeskProperties properties;
    private final Environment environment;
    private final ObjectProvider<BuildProperties> buildProperties;
    private final ObjectProvider<AiStatusReader> aiStatus;
    private final ObjectProvider<WebSocketPresence> presence;
    private final Clock clock;

    public SystemStatusProviderImpl(JdbcClient jdbc, OpsDeskProperties properties, Environment environment,
                                    ObjectProvider<BuildProperties> buildProperties,
                                    ObjectProvider<AiStatusReader> aiStatus, ObjectProvider<WebSocketPresence> presence,
                                    Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.environment = environment;
        this.buildProperties = buildProperties;
        this.aiStatus = aiStatus;
        this.presence = presence;
        this.clock = clock;
    }

    @Override
    public SystemStatusDto current() {
        BuildProperties build = buildProperties.getIfAvailable();
        String[] profiles = environment.getActiveProfiles();
        SystemStatusDto.App app = new SystemStatusDto.App(
                environment.getProperty("spring.application.name", "opsdesk-ai"),
                build != null ? build.getVersion() : "dev",
                profiles.length == 0 ? "default" : String.join(",", profiles));

        AiStatusReader reader = aiStatus.getIfAvailable();
        AiStatusSnapshot ai = reader != null ? reader.snapshot() : new AiStatusSnapshot(AiState.UNAVAILABLE, null, null);

        WebSocketPresence sockets = presence.getIfAvailable();
        Map<String, JobRun> jobs = jobRuns();
        JobRun sla = jobs.get(JOB_SLA_CHECK);
        JobRun autoClose = jobs.get(JOB_AUTO_CLOSE);

        return new SystemStatusDto(
                app,
                new SystemStatusDto.Database(databaseStatus()),
                new SystemStatusDto.Ai(ai.state(), ai.provider(), ai.model()),
                new SystemStatusDto.Email(emailMode(environment)),
                new SystemStatusDto.Storage(properties.storage().isS3() ? "S3" : "LOCAL"),
                new SystemStatusDto.Scheduler(
                        sla == null ? null : sla.lastRunAt(), sla == null ? null : sla.lastError(),
                        autoClose == null ? null : autoClose.lastRunAt(),
                        autoClose == null ? null : autoClose.lastError()),
                new SystemStatusDto.WebSocket(sockets == null ? 0 : sockets.connectedUsers()),
                clock.instant());
    }

    /**
     * SMTP when a mail host is configured, otherwise LOG_ONLY: e-mails are then not sent, and notifications record that
     * honestly. The mail sender applies the same rule.
     */
    public static String emailMode(Environment environment) {
        String host = environment.getProperty("spring.mail.host", "");
        return host.isBlank() ? "LOG_ONLY" : "SMTP";
    }

    private String databaseStatus() {
        try {
            Integer one = jdbc.sql("SELECT 1").query(Integer.class).single();
            return one != null && one == 1 ? "UP" : "DOWN";
        } catch (RuntimeException ex) {
            log.warn("Database health check failed: {}", ex.getClass().getSimpleName());
            return "DOWN";
        }
    }

    private record JobRun(Instant lastRunAt, String lastError) {}

    private Map<String, JobRun> jobRuns() {
        Map<String, JobRun> runs = new HashMap<>();
        try {
            jdbc.sql("SELECT job_name, last_run_at, last_error FROM scheduler_state WHERE job_name IN (:names)")
                    .param("names", java.util.List.of(JOB_SLA_CHECK, JOB_AUTO_CLOSE))
                    .query((rs, n) -> Map.entry(rs.getString("job_name"),
                            new JobRun(Jdbc.instant(rs, "last_run_at"), rs.getString("last_error"))))
                    .list()
                    .forEach(entry -> runs.put(entry.getKey(), entry.getValue()));
        } catch (RuntimeException ex) {
            log.warn("Could not read the scheduler state: {}", ex.getClass().getSimpleName());
        }
        return runs;
    }
}
