package com.opsdesk.auth.dto;

import com.opsdesk.common.limits.Limits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "Enter your current password.") @Size(max = Limits.PASSWORD_MAX) String currentPassword,
        @NotBlank(message = "Enter a new password.") @Size(max = Limits.PASSWORD_MAX, message = "Password is too long.") String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[***]";
    }
}
