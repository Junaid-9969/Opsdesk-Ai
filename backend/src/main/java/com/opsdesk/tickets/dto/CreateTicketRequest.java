package com.opsdesk.tickets.dto;

import com.opsdesk.common.limits.Limits;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.TicketType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Body of {@code POST /tickets}. The requester is never part of it: it is the signed-in user. Text is cleaned and
 * re-checked in {@code TicketFieldRules}; tags in {@code TagNormalizer}.
 */
public record CreateTicketRequest(
        @NotNull(message = "Enter a title.")
        @Size(min = Limits.TITLE_MIN, max = Limits.TITLE_MAX,
                message = "The title must be between " + Limits.TITLE_MIN + " and " + Limits.TITLE_MAX + " characters.")
        String title,
        @NotNull(message = "Describe the problem or the request.")
        @Size(min = Limits.DESCRIPTION_MIN, max = Limits.DESCRIPTION_MAX,
                message = "The description must be between " + Limits.DESCRIPTION_MIN + " and "
                        + Limits.DESCRIPTION_MAX + " characters.")
        String description,
        @NotNull(message = "Choose whether this is an incident or a service request.") TicketType ticketType,
        @NotNull(message = "Choose a category.") UUID categoryId,
        @NotNull(message = "Choose the impact.") Level impact,
        @NotNull(message = "Choose the urgency.") Level urgency,
        List<String> tags) {}
