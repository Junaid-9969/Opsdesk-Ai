package com.opsdesk.sla.api;

import java.time.Instant;

/**
 * One SLA clock as shown to the user. Mirrors {@code SlaClock} in api.models.ts.
 *
 * @param remainingMinutes minutes (business minutes when the policy has a calendar) until {@code dueAt}; negative when
 *                         overdue; null when not applicable (finished, paused without a deadline, no SLA)
 */
public record SlaClockDto(Instant dueAt, SlaState state, Instant metAt, Instant breachedAt, Long remainingMinutes) {}
