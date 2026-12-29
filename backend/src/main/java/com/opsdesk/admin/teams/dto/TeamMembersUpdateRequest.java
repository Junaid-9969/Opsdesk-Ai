package com.opsdesk.admin.teams.dto;

import com.opsdesk.teams.TeamRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** The complete member list: people who are not in it are removed. */
public record TeamMembersUpdateRequest(@NotNull @Size(max = 200) List<@NotNull @Valid Entry> members) {

    public record Entry(@NotNull UUID userId, @NotNull TeamRole teamRole) {}
}
