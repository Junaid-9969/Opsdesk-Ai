package com.opsdesk.tickets.dto;

import com.opsdesk.common.limits.Limits;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Body of {@code POST /tickets/{id}/assignment}. A null (or missing) {@code assigneeId} returns the ticket to its team
 * queue; a null {@code teamId} keeps the current team.
 */
public record AssignRequest(
        UUID assigneeId,
        UUID teamId,
        @Size(max = Limits.REASON_MAX, message = "The reason must be at most " + Limits.REASON_MAX + " characters.")
        String reason) {}
