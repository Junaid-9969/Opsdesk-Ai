package com.opsdesk.teams;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** A support team that owns a ticket queue. Memberships are managed with SQL (table team_memberships). */
@Entity
@Table(name = "teams")
public class Team {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected Team() {
        // for JPA
    }

    public static Team create(UUID id, String name, String description, boolean active, Instant now) {
        Team team = new Team();
        team.id = id;
        team.name = name;
        team.description = description;
        team.active = active;
        team.createdAt = now;
        team.updatedAt = now;
        return team;
    }

    public void update(String name, String description, boolean active, Instant now) {
        this.name = name;
        this.description = description;
        this.active = active;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return active;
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
}
