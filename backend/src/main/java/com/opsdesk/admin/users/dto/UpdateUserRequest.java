package com.opsdesk.admin.users.dto;

import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.users.UserStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Roles and extra permissions are replaced as sets. The e-mail address cannot be changed (it is the sign-in name). */
public record UpdateUserRequest(
        @NotBlank @Size(min = 2, max = 100) String displayName,
        @NotNull UserStatus status,
        @NotEmpty @Size(max = 5) List<@NotNull Role> roles,
        @Size(max = 40) List<@NotNull Permission> extraPermissions) {}
