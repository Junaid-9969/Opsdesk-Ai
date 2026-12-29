package com.opsdesk.tickets.dto;

import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketWorkflow;

/** One status change offered to the caller; mirrors {@code TransitionOption} in api.models.ts. */
public record TransitionOption(TicketStatus to, String label, boolean requiresComment,
                               boolean requiresResolutionSummary) {

    public static TransitionOption of(TicketWorkflow.Option option) {
        return new TransitionOption(option.to(), option.label(), option.requiresComment(),
                option.requiresResolutionSummary());
    }
}
