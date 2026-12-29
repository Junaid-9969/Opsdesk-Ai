package com.opsdesk.admin.api;

import com.opsdesk.ai.api.AiState;
import java.time.Instant;

/** Operational status for administrators. Mirrors {@code SystemStatus} in api.models.ts. */
public record SystemStatusDto(
        App app,
        Database database,
        Ai ai,
        Email email,
        Storage storage,
        Scheduler scheduler,
        WebSocket websocket,
        Instant checkedAt) {

    public record App(String name, String version, String environment) {}

    public record Database(String status) {}

    public record Ai(AiState state, String provider, String model) {}

    /** mode is SMTP when a mail server is configured, LOG_ONLY otherwise. */
    public record Email(String mode) {}

    /** mode is LOCAL or S3. */
    public record Storage(String mode) {}

    /** When each background job last ran and, if that run failed, a short reason (never a stack trace). */
    public record Scheduler(Instant slaCheckLastRunAt, String slaCheckLastError, Instant autoCloseLastRunAt,
                            String autoCloseLastError) {}

    public record WebSocket(int connectedUsers) {}
}
