package com.opsdesk.users;

import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A person who can sign in. Never exposed through the API directly (DTOs only); the password hash is never
 * returned by any endpoint.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role", nullable = false, length = 24)
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = new HashSet<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_permissions", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "permission", nullable = false, length = 40)
    @Enumerated(EnumType.STRING)
    private Set<Permission> extraPermissions = new HashSet<>();

    protected User() {
        // for JPA
    }

    public static User create(UUID id, String email, String displayName, String passwordHash,
                              Collection<Role> roles, boolean mustChangePassword, Instant now) {
        User user = new User();
        user.id = id;
        user.email = email;
        user.displayName = displayName;
        user.passwordHash = passwordHash;
        user.roles = new HashSet<>(roles);
        user.mustChangePassword = mustChangePassword;
        user.passwordChangedAt = mustChangePassword ? null : now;
        user.createdAt = now;
        user.updatedAt = now;
        return user;
    }

    // ---- behaviour ------------------------------------------------------------------------

    public void recordLogin(Instant now) {
        this.lastLoginAt = now;
    }

    /** Sets a new password hash. {@code temporary} forces the user to choose their own at the next sign-in. */
    public void changePassword(String newHash, boolean temporary, Instant now) {
        this.passwordHash = newHash;
        this.mustChangePassword = temporary;
        this.passwordChangedAt = temporary ? null : now;
        this.updatedAt = now;
    }

    public void update(String displayName, UserStatus status, Collection<Role> roles,
                       Collection<Permission> extraPermissions, Instant now) {
        this.displayName = displayName;
        this.status = status;
        this.roles.clear();
        this.roles.addAll(roles);
        this.extraPermissions.clear();
        this.extraPermissions.addAll(extraPermissions);
        this.updatedAt = now;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    // ---- accessors ------------------------------------------------------------------------

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserStatus getStatus() {
        return status;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public Instant getPasswordChangedAt() {
        return passwordChangedAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }

    public Set<Role> getRoles() {
        return Set.copyOf(roles);
    }

    public Set<Permission> getExtraPermissions() {
        return Set.copyOf(extraPermissions);
    }
}
