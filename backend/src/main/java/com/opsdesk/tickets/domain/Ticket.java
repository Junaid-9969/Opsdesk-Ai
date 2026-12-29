package com.opsdesk.tickets.domain;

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
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * The ticket aggregate root. Related rows (comments, events, attachments, links, SLA clocks) are handled by the
 * modules that own them, with SQL; only the ticket's own columns and its tags live here.
 *
 * <p>References to other aggregates are plain UUID columns, not JPA associations: nothing is lazily loaded behind
 * the caller's back, and display names are resolved in batches by {@code RefLookup}.
 *
 * <p>Rules for code that touches tickets with native SQL: call {@code saveAndFlush} first (Hibernate does not flush
 * before JDBC statements) and always {@code version = version + 1} when updating this table directly.
 */
@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    private UUID id;

    @Column(name = "ticket_number", nullable = false, length = 20, updatable = false)
    private String ticketNumber;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "ticket_type", nullable = false, length = 20)
    private TicketType ticketType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TicketStatus status = TicketStatus.NEW;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 10)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "impact", nullable = false, length = 10)
    private Level impact;

    @Enumerated(EnumType.STRING)
    @Column(name = "urgency", nullable = false, length = 10)
    private Level urgency;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    @Column(name = "team_id")
    private UUID teamId;

    @Column(name = "requester_id", nullable = false, updatable = false)
    private UUID requesterId;

    @Column(name = "assignee_id")
    private UUID assigneeId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "first_response_at")
    private Instant firstResponseAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "reopen_count", nullable = false)
    private int reopenCount;

    @Column(name = "resolution_summary", columnDefinition = "text")
    private String resolutionSummary;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "ticket_tags", joinColumns = @JoinColumn(name = "ticket_id"))
    @Column(name = "tag", nullable = false, length = 30)
    private Set<String> tags = new LinkedHashSet<>();

    protected Ticket() {
        // for JPA
    }

    /** A new ticket in status NEW. The caller supplies the number (from {@code ticket_number_seq}) and the priority. */
    public static Ticket create(UUID id, String ticketNumber, String title, String description, TicketType type,
                                Priority priority, Level impact, Level urgency, UUID categoryId, UUID teamId,
                                UUID requesterId, Collection<String> tags, Instant now) {
        Ticket ticket = new Ticket();
        ticket.id = id;
        ticket.ticketNumber = ticketNumber;
        ticket.title = title;
        ticket.description = description;
        ticket.ticketType = type;
        ticket.priority = priority;
        ticket.impact = impact;
        ticket.urgency = urgency;
        ticket.categoryId = categoryId;
        ticket.teamId = teamId;
        ticket.requesterId = requesterId;
        ticket.tags = new LinkedHashSet<>(tags);
        ticket.status = TicketStatus.NEW;
        ticket.createdAt = now;
        ticket.updatedAt = now;
        return ticket;
    }

    // ---- state changes (rules live in the services; these only keep the columns consistent) ----

    /**
     * Moves to a new status and keeps the dependent timestamps consistent: RESOLVED sets resolved_at, CLOSED sets
     * closed_at, REOPENED clears both and counts the reopening.
     */
    public void applyStatus(TicketStatus to, Instant now) {
        this.status = to;
        this.updatedAt = now;
        switch (to) {
            case RESOLVED -> this.resolvedAt = now;
            case CLOSED -> this.closedAt = now;
            case REOPENED -> {
                this.resolvedAt = null;
                this.closedAt = null;
                this.reopenCount++;
            }
            default -> { }
        }
    }

    public void setResolutionSummary(String summary, Instant now) {
        this.resolutionSummary = summary;
        this.updatedAt = now;
    }

    public void assignTo(UUID assigneeId, Instant now) {
        this.assigneeId = assigneeId;
        this.updatedAt = now;
    }

    public void moveToTeam(UUID teamId, Instant now) {
        this.teamId = teamId;
        this.updatedAt = now;
    }

    public void changePriority(Priority priority, Level impact, Level urgency, Instant now) {
        this.priority = priority;
        this.impact = impact;
        this.urgency = urgency;
        this.updatedAt = now;
    }

    public void changeTitle(String title, Instant now) {
        this.title = title;
        this.updatedAt = now;
    }

    public void changeCategory(UUID categoryId, Instant now) {
        this.categoryId = categoryId;
        this.updatedAt = now;
    }

    public void replaceTags(Collection<String> newTags, Instant now) {
        this.tags.clear();
        this.tags.addAll(newTags);
        this.updatedAt = now;
    }

    public void markFirstResponse(Instant at, Instant now) {
        if (this.firstResponseAt == null) {
            this.firstResponseAt = at;
            this.updatedAt = now;
        }
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    // ---- accessors ------------------------------------------------------------------------

    public UUID getId() {
        return id;
    }

    public String getTicketNumber() {
        return ticketNumber;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public TicketType getTicketType() {
        return ticketType;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Priority getPriority() {
        return priority;
    }

    public Level getImpact() {
        return impact;
    }

    public Level getUrgency() {
        return urgency;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public UUID getTeamId() {
        return teamId;
    }

    public UUID getRequesterId() {
        return requesterId;
    }

    public UUID getAssigneeId() {
        return assigneeId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getFirstResponseAt() {
        return firstResponseAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public int getReopenCount() {
        return reopenCount;
    }

    public String getResolutionSummary() {
        return resolutionSummary;
    }

    public Long getVersion() {
        return version;
    }

    public Set<String> getTags() {
        return Set.copyOf(tags);
    }
}
