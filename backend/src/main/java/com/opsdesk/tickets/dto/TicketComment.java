package com.opsdesk.tickets.dto;

import com.opsdesk.common.ref.UserRef;
import com.opsdesk.tickets.domain.CommentVisibility;
import java.time.Instant;
import java.util.UUID;

/** A comment or internal note; mirrors {@code TicketComment} in api.models.ts. */
public record TicketComment(UUID id, UserRef author, String body, CommentVisibility visibility, boolean aiAssisted,
                            Instant createdAt) {}
