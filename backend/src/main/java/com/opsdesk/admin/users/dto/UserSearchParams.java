package com.opsdesk.admin.users.dto;

import com.opsdesk.security.Role;
import com.opsdesk.users.UserStatus;

/** Query parameters of {@code GET /admin/users}; {@code sort} is {@code displayName|email|createdAt|lastLoginAt|status[,asc|desc]}. */
public record UserSearchParams(String q, Role role, UserStatus status, Integer page, Integer size, String sort) {}
