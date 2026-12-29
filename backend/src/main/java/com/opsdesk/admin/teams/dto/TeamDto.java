package com.opsdesk.admin.teams.dto;

import com.opsdesk.common.ref.UserRef;
import java.util.List;
import java.util.UUID;

/** {@code Team} in api.models.ts. */
public record TeamDto(UUID id, String name, String description, boolean active, int memberCount, List<UserRef> leads) {}
