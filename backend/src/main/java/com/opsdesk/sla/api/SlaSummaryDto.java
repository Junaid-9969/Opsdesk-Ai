package com.opsdesk.sla.api;

/** Both SLA clocks of a ticket. Mirrors {@code SlaSummary} in api.models.ts. {@code state} is the worst of the two. */
public record SlaSummaryDto(
        String policyName, SlaState state, boolean paused, SlaClockDto firstResponse, SlaClockDto resolution) {}
