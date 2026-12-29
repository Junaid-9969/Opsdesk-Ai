package com.opsdesk.admin.teams.dto;

import com.opsdesk.teams.TeamRole;
import java.util.UUID;

/** {@code TeamMember} in api.models.ts; {@code openTickets} counts open tickets of this team assigned to the person. */
public record TeamMemberDto(UUID userId, String displayName, String email, TeamRole teamRole, long openTickets) {}
