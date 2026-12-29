package com.opsdesk.tickets.dto;

import com.opsdesk.common.limits.Limits;
import com.opsdesk.tickets.domain.TicketStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /tickets/{id}/transitions}. The comment becomes a public comment of the ticket; the resolution
 * summary is only used when resolving.
 */
public record TransitionRequest(
        @NotNull(message = "Choose the new status.") TicketStatus to,
        @Size(max = Limits.COMMENT_MAX, message = "The comment must be at most " + Limits.COMMENT_MAX + " characters.")
        String comment,
        @Size(max = Limits.RESOLUTION_SUMMARY_MAX,
                message = "The resolution summary must be at most " + Limits.RESOLUTION_SUMMARY_MAX + " characters.")
        String resolutionSummary) {}
