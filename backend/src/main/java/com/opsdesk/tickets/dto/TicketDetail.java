package com.opsdesk.tickets.dto;

import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.sla.api.SlaSummaryDto;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A ticket as shown on its detail page; mirrors {@code TicketDetail} in api.models.ts. {@code allowedTransitions} and
 * {@code actions} are computed for the caller; nothing staff-only is ever part of this record.
 */
public record TicketDetail(
        UUID id,
        String ticketNumber,
        String title,
        String description,
        TicketType ticketType,
        TicketStatus status,
        Priority priority,
        Level impact,
        Level urgency,
        CategoryRef category,
        TeamRef team,
        UserRef requester,
        UserRef assignee,
        List<String> tags,
        Instant createdAt,
        Instant updatedAt,
        Instant firstResponseAt,
        Instant resolvedAt,
        Instant closedAt,
        int reopenCount,
        String resolutionSummary,
        SlaSummaryDto sla,
        List<RelatedTicket> relatedTickets,
        List<TransitionOption> allowedTransitions,
        TicketActions actions) {}
