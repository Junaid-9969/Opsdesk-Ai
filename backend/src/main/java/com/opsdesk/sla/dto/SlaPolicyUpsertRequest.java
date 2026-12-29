package com.opsdesk.sla.dto;

import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record SlaPolicyUpsertRequest(
        @NotBlank @Size(min = 2, max = 120) String name,
        @NotNull TicketType ticketType,
        @NotNull Priority priority,
        UUID businessCalendarId,
        @NotNull Integer firstResponseMinutes,
        @NotNull Integer resolutionMinutes,
        @NotNull Integer escalationThresholdPercent,
        @NotNull Boolean active) {}
