package com.opsdesk.admin.users.dto;

import com.opsdesk.auth.dto.TeamMembershipDto;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.users.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code AdminUser} in api.models.ts. Never contains anything secret: no hash, no session data. */
public record AdminUserDto(
        UUID id,
        String email,
        String displayName,
        UserStatus status,
        List<Role> roles,
        List<Permission> extraPermissions,
        List<TeamMembershipDto> teams,
        boolean mustChangePassword,
        Instant lastLoginAt,
        Instant createdAt) {}
