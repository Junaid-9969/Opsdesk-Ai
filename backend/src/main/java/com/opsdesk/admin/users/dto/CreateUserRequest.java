package com.opsdesk.admin.users.dto;

import com.opsdesk.common.limits.Limits;
import com.opsdesk.security.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The temporary password is hashed at once, never stored or logged in clear text; the person must change it at first sign-in. */
public record CreateUserRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 2, max = 100) String displayName,
        @NotEmpty @Size(max = 5) List<@NotNull Role> roles,
        @NotBlank @Size(max = Limits.PASSWORD_MAX) String temporaryPassword) {}
