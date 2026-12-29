package com.opsdesk.audit;

import com.opsdesk.common.ref.UserRef;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** One row of the audit trail as returned by the API. Mirrors {@code AuditEvent} in api.models.ts. */
public record AuditEventDto(
        UUID id,
        Instant occurredAt,
        UserRef actor,
        String action,
        String entityType,
        String entityId,
        String summary,
        Map<String, String> details,
        String correlationId,
        String clientIp) {}
