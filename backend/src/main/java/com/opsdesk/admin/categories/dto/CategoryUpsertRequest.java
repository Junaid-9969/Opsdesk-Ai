package com.opsdesk.admin.categories.dto;

import com.opsdesk.tickets.domain.TicketType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** {@code ticketType == null} offers the category for both incidents and service requests. */
public record CategoryUpsertRequest(
        @NotBlank @Size(min = 2, max = 80) String name,
        @Size(max = 300) String description,
        TicketType ticketType,
        UUID defaultTeamId,
        Boolean active) {}
