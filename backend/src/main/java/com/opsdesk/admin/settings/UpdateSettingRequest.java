package com.opsdesk.admin.settings;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateSettingRequest(@NotNull @Size(max = 500) String value) {}
