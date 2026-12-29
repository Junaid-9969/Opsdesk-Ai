package com.opsdesk.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * The authenticated principal: who the caller is, which roles and permissions they hold right now, and which
 * teams they belong to or lead.
 *
 * <p>An instance is rebuilt from the database on <em>every</em> request ({@link UserRefreshFilter}), so a revoked
 * permission or a disabled account takes effect immediately, even for a session that was created earlier. The copy
 * stored in the session only identifies the user.
 *
 * <p>{@link #getUsername()} returns the user's id (not the e-mail address): it is what Spring Session indexes
 * sessions by, and an id fits the 100-character column and carries no personal data.
 */
public final class AppUser implements UserDetails, CredentialsContainer {

    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String email;
    private final String displayName;
    private String passwordHash;
    private final boolean enabled;
    private final boolean mustChangePassword;
    private final Set<Role> roles;
    private final Set<Permission> permissions;
    private final Set<UUID> memberTeamIds;
    private final Set<UUID> ledTeamIds;
    private final List<GrantedAuthority> authorities;

    public AppUser(
            UUID id,
            String email,
            String displayName,
            String passwordHash,
            boolean enabled,
            boolean mustChangePassword,
            Collection<Role> roles,
            Collection<Permission> extraPermissions,
            Collection<UUID> memberTeamIds,
            Collection<UUID> ledTeamIds) {
        this.id = Objects.requireNonNull(id);
        this.email = Objects.requireNonNull(email);
        this.displayName = Objects.requireNonNull(displayName);
        this.passwordHash = passwordHash;
        this.enabled = enabled;
        this.mustChangePassword = mustChangePassword;
        this.roles = roles.isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(roles);
        Set<Permission> effective = EnumSet.noneOf(Permission.class);
        effective.addAll(Role.permissionsOf(this.roles));
        effective.addAll(extraPermissions);
        this.permissions = effective;
        this.memberTeamIds = new HashSet<>(memberTeamIds);
        this.ledTeamIds = new HashSet<>(ledTeamIds);
        this.memberTeamIds.addAll(this.ledTeamIds);
        List<GrantedAuthority> granted = new ArrayList<>();
        for (Role role : this.roles) {
            granted.add(new SimpleGrantedAuthority(role.authority()));
        }
        for (Permission permission : this.permissions) {
            granted.add(new SimpleGrantedAuthority(permission.authority()));
        }
        this.authorities = List.copyOf(granted);
    }

    // ---- identity -------------------------------------------------------------------------

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public Set<Role> getRoles() {
        return Set.copyOf(roles);
    }

    /** Effective permissions: those of all roles plus the ones granted directly. */
    public Set<Permission> getPermissions() {
        return Set.copyOf(permissions);
    }

    /** Teams the user belongs to (as member or lead). Inactive teams are not included. */
    public Set<UUID> getMemberTeamIds() {
        return Set.copyOf(memberTeamIds);
    }

    /** Teams the user leads. */
    public Set<UUID> getLedTeamIds() {
        return Set.copyOf(ledTeamIds);
    }

    // ---- authorization helpers -------------------------------------------------------------

    public boolean has(Permission permission) {
        return permissions.contains(permission);
    }

    public boolean hasAny(Permission... any) {
        for (Permission permission : any) {
            if (permissions.contains(permission)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }

    public boolean isMemberOf(UUID teamId) {
        return teamId != null && memberTeamIds.contains(teamId);
    }

    public boolean leads(UUID teamId) {
        return teamId != null && ledTeamIds.contains(teamId);
    }

    /** True for support staff: anyone who works on tickets of other people. */
    public boolean isStaff() {
        return has(Permission.TICKET_VIEW_TEAM) || has(Permission.TICKET_VIEW_ALL);
    }

    /** E-mail addresses of other users are shown to staff and user administrators only. */
    public boolean canSeeEmails() {
        return isStaff() || has(Permission.USER_MANAGE);
    }

    // ---- UserDetails ----------------------------------------------------------------------

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return id.toString();
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public void eraseCredentials() {
        this.passwordHash = null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AppUser that && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "AppUser[" + id + "]";
    }
}
