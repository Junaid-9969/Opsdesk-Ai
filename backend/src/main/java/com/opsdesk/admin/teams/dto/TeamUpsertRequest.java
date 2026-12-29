package com.opsdesk.admin.teams.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code active} is optional: a new team is active, an update without it keeps the current state. */
public record TeamUpsertRequest(
        @NotBlank @Size(min = 2, max = 80) String name,
        @Size(max = 500) String description,
        Boolean active) {}
