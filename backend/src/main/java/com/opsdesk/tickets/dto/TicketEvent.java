package com.opsdesk.tickets.dto;

import com.opsdesk.common.ref.UserRef;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.TicketEventType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** One entry of the immutable ticket history; mirrors {@code TicketEvent} in api.models.ts. */
public record TicketEvent(UUID id, TicketEventType type, UserRef actor, Instant createdAt, CommentVisibility visibility,
                          String summary, Map<String, String> details) {}
