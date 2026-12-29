package com.opsdesk.tickets.api;

import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.sla.api.SlaState;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import java.time.Instant;
import java.util.UUID;

/** A ticket as shown in lists and dashboards. Mirrors {@code TicketSummary} in api.models.ts. */
public record TicketSummaryDto(
        UUID id,
        String ticketNumber,
        String title,
        TicketType ticketType,
        TicketStatus status,
        Priority priority,
        CategoryRef category,
        TeamRef team,
        UserRef requester,
        UserRef assignee,
        SlaState slaState,
        Instant resolutionDueAt,
        Instant createdAt,
        Instant updatedAt) {}
