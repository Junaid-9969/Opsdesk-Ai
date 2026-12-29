package com.opsdesk.auth.dto;

import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import java.util.List;
import java.util.UUID;

/**
 * The signed-in user as the UI sees it. {@code permissions} are the effective permissions and are a hint for showing or
 * hiding controls only; the backend checks them again on every request. Mirrors {@code CurrentUser} in api.models.ts.
 */
public record CurrentUserDto(
        UUID id,
        String email,
        String displayName,
        List<Role> roles,
        List<Permission> permissions,
        List<TeamMembershipDto> teams,
        boolean mustChangePassword) {}
