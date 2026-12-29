package com.opsdesk.ai.dto;

import com.opsdesk.ai.AiFeature;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/** The administrator's changes to the AI switches. Every feature must be present so that nothing changes by omission. */
public record AiAdminConfigUpdate(
        boolean enabled,
        @Size(max = 100) String model,
        @NotNull Map<AiFeature, Boolean> features,
        @Min(1) @Max(120) int perUserPerMinute,
        @Min(1) @Max(5000) int perUserPerDay) {}
