package com.opsdesk.tickets.dto;

import com.opsdesk.tickets.domain.TicketLinkType;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Body of {@code POST /tickets/{id}/links}. */
public record LinkTicketRequest(
        @NotNull(message = "Choose the ticket to link.") UUID relatedTicketId,
        @NotNull(message = "Choose the type of link.") TicketLinkType linkType) {}
