package com.opsdesk.admin.categories.dto;

import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.tickets.domain.TicketType;
import java.util.UUID;

/** {@code Category} in api.models.ts. {@code defaultTeam} is only filled for people who work with teams. */
public record CategoryDto(UUID id, String name, String description, TicketType ticketType, TeamRef defaultTeam,
                          boolean active) {}
