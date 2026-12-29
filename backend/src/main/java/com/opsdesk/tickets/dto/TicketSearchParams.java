package com.opsdesk.tickets.dto;

import com.opsdesk.sla.api.SlaState;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * The filters of {@code GET /tickets}; mirrors {@code TicketSearchParams} in api.models.ts. The controller assembles it
 * from the query string. {@code scope} only ever narrows what the caller is allowed to see.
 */
public record TicketSearchParams(
        String q,
        List<TicketStatus> status,
        List<Priority> priority,
        TicketType ticketType,
        UUID categoryId,
        UUID teamId,
        UUID assigneeId,
        Scope scope,
        Assignment assignment,
        List<SlaState> slaState,
        Boolean overdue,
        Boolean open,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
        Integer page,
        Integer size,
        String sort) {

    /** Which of the visible tickets to show. */
    public enum Scope { MY_REQUESTS, ASSIGNED_TO_ME, MY_TEAMS, ALL }

    public enum Assignment { UNASSIGNED, ASSIGNED }
}
