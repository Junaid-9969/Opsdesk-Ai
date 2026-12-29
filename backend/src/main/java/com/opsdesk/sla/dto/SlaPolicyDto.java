package com.opsdesk.sla.dto;

import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketType;
import java.util.UUID;

/** {@code SlaPolicy} in api.models.ts. A null calendar means the targets are wall-clock minutes (24x7). */
public record SlaPolicyDto(UUID id, String name, TicketType ticketType, Priority priority, UUID businessCalendarId,
                           String businessCalendarName, int firstResponseMinutes, int resolutionMinutes,
                           int escalationThresholdPercent, boolean active) {}
