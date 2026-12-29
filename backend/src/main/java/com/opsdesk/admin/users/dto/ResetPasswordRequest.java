package com.opsdesk.admin.users.dto;

import com.opsdesk.common.limits.Limits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(@NotBlank @Size(max = Limits.PASSWORD_MAX) String temporaryPassword) {}
