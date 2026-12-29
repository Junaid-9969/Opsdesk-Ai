package com.opsdesk.categories;

import com.opsdesk.tickets.domain.TicketType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/** A ticket category such as "Network" or "Access request". A category may route tickets to a default team. */
@Entity
@Table(name = "ticket_categories")
public class TicketCategory {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "description", length = 300)
    private String description;

    /** Null: usable for both incidents and service requests. */
    @Enumerated(EnumType.STRING)
    @Column(name = "ticket_type", length = 20)
    private TicketType ticketType;

    @Column(name = "default_team_id")
    private UUID defaultTeamId;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected TicketCategory() {
        // for JPA
    }

    public static TicketCategory create(UUID id, String name, String description, TicketType ticketType,
                                        UUID defaultTeamId, boolean active, int sortOrder, Instant now) {
        TicketCategory category = new TicketCategory();
        category.id = id;
        category.name = name;
        category.description = description;
        category.ticketType = ticketType;
        category.defaultTeamId = defaultTeamId;
        category.active = active;
        category.sortOrder = sortOrder;
        category.createdAt = now;
        category.updatedAt = now;
        return category;
    }

    public void update(String name, String description, TicketType ticketType, UUID defaultTeamId, boolean active,
                       Instant now) {
        this.name = name;
        this.description = description;
        this.ticketType = ticketType;
        this.defaultTeamId = defaultTeamId;
        this.active = active;
        this.updatedAt = now;
    }

    /** Whether tickets of the given type may use this category. */
    public boolean accepts(TicketType type) {
        return ticketType == null || ticketType == type;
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

    public TicketType getTicketType() {
        return ticketType;
    }

    public UUID getDefaultTeamId() {
        return defaultTeamId;
    }

    public boolean isActive() {
        return active;
    }

    public int getSortOrder() {
        return sortOrder;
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
