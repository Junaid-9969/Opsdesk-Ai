package com.opsdesk.auth.dto;

import com.opsdesk.teams.TeamRole;
import java.util.UUID;

/** A team the user belongs to. Mirrors {@code TeamMembershipDto} in api.models.ts. */
public record TeamMembershipDto(UUID teamId, String teamName, TeamRole teamRole) {}
