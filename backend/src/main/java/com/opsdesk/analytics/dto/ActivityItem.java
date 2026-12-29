package com.opsdesk.analytics.dto;

import java.time.Instant;
import java.util.UUID;

/** One line of "recent activity". Mirrors {@code ActivityItem} in api.models.ts. */
public record ActivityItem(Instant at, UUID ticketId, String ticketNumber, String summary) {}
