package com.opsdesk.tickets.dto;

import com.opsdesk.tickets.domain.TicketLinkType;
import com.opsdesk.tickets.domain.TicketStatus;
import java.util.UUID;

/** A ticket linked to the one being shown; mirrors {@code RelatedTicket} in api.models.ts. */
public record RelatedTicket(UUID id, String ticketNumber, String title, TicketStatus status, TicketLinkType linkType) {}
