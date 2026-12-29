package com.opsdesk.admin.audit;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * Query parameters of {@code GET /audit/events} and the CSV export. {@code from} and {@code to} are inclusive calendar
 * days (UTC). {@code entityId} narrows to the history of one object, e.g. one ticket or one user.
 */
public record AuditSearchParams(
        UUID actorId,
        String action,
        String entityType,
        String entityId,
        String q,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        Integer page,
        Integer size) {

    AuditSearchParams withRange(LocalDate newFrom, LocalDate newTo) {
        return new AuditSearchParams(actorId, action, entityType, entityId, q, newFrom, newTo, page, size);
    }
}
