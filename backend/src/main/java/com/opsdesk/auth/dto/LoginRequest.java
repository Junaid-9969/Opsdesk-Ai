package com.opsdesk.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "Enter your e-mail address.") @Size(max = 254, message = "E-mail address is too long.") String email,
        @NotBlank(message = "Enter your password.") @Size(max = 200, message = "Password is too long.") String password) {

    /** Keeps the password out of logs even if a request object is ever printed. */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
