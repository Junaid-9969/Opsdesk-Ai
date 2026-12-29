package com.opsdesk.tickets.service;

import com.opsdesk.categories.TicketCategory;
import com.opsdesk.categories.TicketCategoryRepository;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.common.util.Texts;
import com.opsdesk.idempotency.IdempotencyService;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.settings.AppSettingsService;
import com.opsdesk.settings.SettingKeys;
import com.opsdesk.teams.Team;
import com.opsdesk.teams.TeamRepository;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.PriorityMatrix;
import com.opsdesk.tickets.domain.Ticket;
import com.opsdesk.tickets.domain.TicketEventType;
import com.opsdesk.tickets.domain.TicketRepository;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import com.opsdesk.tickets.domain.TicketVisibility;
import com.opsdesk.tickets.domain.TicketWorkflow;
import com.opsdesk.tickets.dto.AssignRequest;
import com.opsdesk.tickets.dto.CreateCommentRequest;
import com.opsdesk.tickets.dto.CreateTicketRequest;
import com.opsdesk.tickets.dto.LinkTicketRequest;
import com.opsdesk.tickets.dto.TicketComment;
import com.opsdesk.tickets.dto.TicketDetail;
import com.opsdesk.tickets.dto.TransitionRequest;
import com.opsdesk.tickets.dto.UpdateTicketRequest;
import com.opsdesk.tickets.event.TicketAssignmentChangedEvent;
import com.opsdesk.tickets.event.TicketCommentAddedEvent;
import com.opsdesk.tickets.event.TicketCreatedEvent;
import com.opsdesk.tickets.event.TicketFieldsUpdatedEvent;
import com.opsdesk.tickets.event.TicketPriorityChangedEvent;
import com.opsdesk.tickets.event.TicketRef;
import com.opsdesk.tickets.event.TicketStatusChangedEvent;
import com.opsdesk.tickets.history.TicketEventRecorder;
import com.opsdesk.users.User;
import com.opsdesk.users.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every change to a ticket. One public method is one transaction: the change, its history entries and the domain events
 * that other modules (SLA, notifications) react to commit or roll back together.
 *
 * <p>Order of work inside a command: check the rules, change the aggregate, {@code saveAndFlush} (so that a concurrent
 * change fails here, before anything else was written), then record history and publish events. The history entries of
 * one command are given timestamps one microsecond apart so that they always read in the order things happened.
 */
@Service
public class TicketCommandService {

    public static final String OP_CREATE = "TICKET_CREATE";
    public static final String OP_COMMENT = "TICKET_COMMENT";

    /** PostgreSQL stores microseconds: the smallest step that keeps history entries of one command in order. */
    private static final long ONE_MICRO = 1_000L;

    /** The result of an operation protected by an Idempotency-Key. {@code replayed} is true for a repeated request. */
    public record Outcome<T>(T value, boolean replayed) {}

    private final TicketRepository tickets;
    private final TicketCategoryRepository categories;
    private final TeamRepository teams;
    private final UserRepository users;
    private final TicketReadService read;
    private final TicketEventRecorder history;
    private final IdempotencyService idempotency;
    private final AppSettingsService settings;
    private final RefLookup refs;
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;

    public TicketCommandService(TicketRepository tickets, TicketCategoryRepository categories, TeamRepository teams,
                                UserRepository users, TicketReadService read, TicketEventRecorder history,
                                IdempotencyService idempotency, AppSettingsService settings, RefLookup refs,
                                JdbcClient jdbc, ApplicationEventPublisher publisher, Clock clock) {
        this.tickets = tickets;
        this.categories = categories;
        this.teams = teams;
        this.users = users;
        this.read = read;
        this.history = history;
        this.idempotency = idempotency;
        this.settings = settings;
        this.refs = refs;
        this.jdbc = jdbc;
        this.publisher = publisher;
        this.clock = clock;
    }

    // ---- create -------------------------------------------------------------------------------

    @Transactional
    public Outcome<TicketDetail> create(AppUser actor, CreateTicketRequest request, String idempotencyHeader) {
        require(actor, Permission.TICKET_CREATE);
        String key = IdempotencyService.validate(idempotencyHeader);
        if (key != null) {
            Optional<UUID> existing = idempotency.lockAndFind(actor.getId(), OP_CREATE, key);
            if (existing.isPresent()) {
                return new Outcome<>(read.detail(existing.get(), actor), true);
            }
        }
        String title = TicketFieldRules.title(request.title());
        String description = TicketFieldRules.description(request.description());
        List<String> tags = TagNormalizer.normalize(request.tags());
        TicketCategory category = activeCategory(request.categoryId(), request.ticketType());
        UUID teamId = category.getDefaultTeamId() == null
                ? null
                : teams.findById(category.getDefaultTeamId()).filter(Team::isActive).map(Team::getId).orElse(null);
        Priority priority = PriorityMatrix.priorityFor(request.impact(), request.urgency());

        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        long sequence = jdbc.sql("SELECT nextval('ticket_number_seq')").query(Long.class).single();
        String number = String.format(Locale.ROOT, "OPS-%06d", sequence);
        Ticket ticket = Ticket.create(id, number, title, description, request.ticketType(), priority,
                request.impact(), request.urgency(), category.getId(), teamId, actor.getId(), tags, now);
        tickets.saveAndFlush(ticket);

        Map<String, String> details = new LinkedHashMap<>();
        details.put("type", request.ticketType().name());
        details.put("category", category.getName());
        details.put("priority", priority.name());
        details.put("impact", request.impact().name());
        details.put("urgency", request.urgency().name());
        history.record(id, number, TicketEventType.CREATED, actor.getId(), "Ticket created", details, now);
        publisher.publishEvent(new TicketCreatedEvent(TicketRef.of(ticket), actor.getId(), now,
                ticket.getTicketType(), priority));
        if (key != null) {
            idempotency.remember(actor.getId(), OP_CREATE, key, id, now);
        }
        return new Outcome<>(read.assemble(ticket, actor), false);
    }

    // ---- edit ---------------------------------------------------------------------------------

    @Transactional
    public TicketDetail update(AppUser actor, UUID id, UpdateTicketRequest request) {
        Ticket ticket = read.loadVisible(id, actor);
        requireEditable(actor, ticket);
        if (request.hasNoFields()) {
            return read.assemble(ticket, actor);
        }
        Instant now = clock.instant();
        String reason = TicketFieldRules.optionalReason(request.reason());
        Map<String, String> fieldDetails = new LinkedHashMap<>();
        Set<String> changed = new LinkedHashSet<>();

        if (request.title() != null) {
            String title = TicketFieldRules.title(request.title());
            if (!title.equals(ticket.getTitle())) {
                fieldDetails.put("title", Texts.truncate(ticket.getTitle(), 150) + " → " + Texts.truncate(title, 150));
                ticket.changeTitle(title, now);
                changed.add("title");
            }
        }
        String categoryFrom = null;
        String categoryTo = null;
        if (request.categoryId() != null && !request.categoryId().equals(ticket.getCategoryId())) {
            TicketCategory category = activeCategory(request.categoryId(), ticket.getTicketType());
            categoryFrom = categoryName(ticket.getCategoryId());
            categoryTo = category.getName();
            ticket.changeCategory(category.getId(), now);
            changed.add("category");
        }
        if (request.tags() != null) {
            List<String> tags = TagNormalizer.normalize(request.tags());
            if (!new HashSet<>(tags).equals(new HashSet<>(ticket.getTags()))) {
                fieldDetails.put("tags", String.join(", ", ticket.getTags().stream().sorted().toList())
                        + " → " + String.join(", ", tags));
                ticket.replaceTags(tags, now);
                changed.add("tags");
            }
        }
        Priority priorityBefore = ticket.getPriority();
        TicketRules.PriorityPlan plan = TicketRules.planPriority(priorityBefore, ticket.getImpact(),
                ticket.getUrgency(), request.priority(), request.impact(), request.urgency(), reason);
        if (plan.changesAnything()) {
            Level impactBefore = ticket.getImpact();
            Level urgencyBefore = ticket.getUrgency();
            ticket.changePriority(plan.priority(), plan.impact(), plan.urgency(), now);
            if (plan.impactChanged()) {
                fieldDetails.put("impact", impactBefore + " → " + plan.impact());
            }
            if (plan.urgencyChanged()) {
                fieldDetails.put("urgency", urgencyBefore + " → " + plan.urgency());
            }
            if (!plan.priorityChanged()) {
                if (plan.impactChanged()) {
                    changed.add("impact");
                }
                if (plan.urgencyChanged()) {
                    changed.add("urgency");
                }
            }
        }
        if (changed.isEmpty() && !plan.priorityChanged()) {
            return read.assemble(ticket, actor);
        }
        tickets.saveAndFlush(ticket);

        TicketRef ref = TicketRef.of(ticket);
        int step = 0;
        if (plan.priorityChanged()) {
            Map<String, String> details = new LinkedHashMap<>();
            details.put("from", priorityBefore.name());
            details.put("to", plan.priority().name());
            details.put("manualOverride", String.valueOf(plan.manualOverride()));
            if (reason != null) {
                details.put("reason", reason);
            }
            history.record(id, ticket.getTicketNumber(), TicketEventType.PRIORITY_CHANGED, actor.getId(),
                    "Priority changed from " + pretty(priorityBefore) + " to " + pretty(plan.priority()), details,
                    after(now, step++));
            publisher.publishEvent(new TicketPriorityChangedEvent(ref, actor.getId(), now, ticket.getTicketType(),
                    priorityBefore, plan.priority()));
        }
        if (categoryTo != null) {
            Map<String, String> details = new LinkedHashMap<>();
            details.put("from", categoryFrom);
            details.put("to", categoryTo);
            history.record(id, ticket.getTicketNumber(), TicketEventType.CATEGORY_CHANGED, actor.getId(),
                    "Category changed from " + categoryFrom + " to " + categoryTo, details, after(now, step++));
        }
        if (!fieldDetails.isEmpty()) {
            history.record(id, ticket.getTicketNumber(), TicketEventType.FIELDS_UPDATED, actor.getId(),
                    "Updated " + String.join(", ", fieldDetails.keySet()), fieldDetails, after(now, step));
        }
        if (!changed.isEmpty()) {
            publisher.publishEvent(new TicketFieldsUpdatedEvent(ref, actor.getId(), now, Set.copyOf(changed)));
        }
        return read.assemble(ticket, actor);
    }

    // ---- status -------------------------------------------------------------------------------

    @Transactional
    public TicketDetail transition(AppUser actor, UUID id, TransitionRequest request) {
        Ticket ticket = read.loadVisible(id, actor);
        Instant now = clock.instant();
        TicketStatus from = ticket.getStatus();
        TicketStatus to = request.to();
        boolean staff = actor.has(Permission.TICKET_TRANSITION) && TicketVisibility.isStaffFor(actor, ticket);
        boolean requester = actor.getId().equals(ticket.getRequesterId());
        boolean reopenWindowOpen = TicketWorkflow.isReopenWindowOpen(ticket.getResolvedAt(), now,
                settings.getInt(SettingKeys.REOPEN_WINDOW_DAYS));
        TicketWorkflow.Option option = TicketWorkflow.assertTransition(from, to, staff, requester, reopenWindowOpen);

        String comment = TicketFieldRules.optionalComment(request.comment());
        String resolution = TicketFieldRules.optionalResolutionSummary(request.resolutionSummary());
        if (option.requiresComment() && comment == null) {
            throw ApiException.validation("comment", to == TicketStatus.WAITING_FOR_USER
                    ? "Tell the requester what you need from them."
                    : "Add a comment that explains this change.");
        }
        if (option.requiresResolutionSummary() && resolution == null) {
            throw ApiException.validation("resolutionSummary", "Describe how the problem was solved.");
        }
        if ((TicketWorkflow.requiresAssignee(to) || to == TicketStatus.WAITING_FOR_USER)
                && ticket.getAssigneeId() == null) {
            throw ApiException.businessRule("Accept or assign the ticket before you continue with it.");
        }

        ticket.applyStatus(to, now);
        if (to == TicketStatus.RESOLVED) {
            ticket.setResolutionSummary(resolution, now);
        }
        StoredComment stored = comment == null
                ? null
                : storeComment(ticket, actor, comment, CommentVisibility.PUBLIC, false, false, now);
        tickets.saveAndFlush(ticket);

        Map<String, String> details = new LinkedHashMap<>();
        details.put("from", from.name());
        details.put("to", to.name());
        if (to == TicketStatus.RESOLVED) {
            details.put("resolutionSummary", Texts.truncate(resolution, 500));
        }
        history.record(id, ticket.getTicketNumber(), eventTypeFor(to), actor.getId(),
                "Status changed from " + TicketWorkflow.label(from) + " to " + TicketWorkflow.label(to), details, now);
        publisher.publishEvent(new TicketStatusChangedEvent(TicketRef.of(ticket), actor.getId(), now, from, to, false));
        if (stored != null) {
            announceComment(ticket, actor, stored, CommentVisibility.PUBLIC, after(now, 1));
        }
        return read.assemble(ticket, actor);
    }

    // ---- assignment ---------------------------------------------------------------------------

    /** Assigns, reassigns or unassigns the ticket and/or moves it to another team. Team leads of the ticket's team and administrators only. */
    @Transactional
    public TicketDetail assign(AppUser actor, UUID id, AssignRequest request) {
        Ticket ticket = read.loadVisible(id, actor);
        if (!TicketVisibility.canAssignOthers(actor, ticket.getTeamId())) {
            throw ApiException.forbidden("Only the lead of the team or an administrator can assign this ticket.");
        }
        requireNotClosed(ticket);
        Instant now = clock.instant();
        String reason = TicketFieldRules.optionalReason(request.reason());

        UUID oldTeamId = ticket.getTeamId();
        UUID oldAssigneeId = ticket.getAssigneeId();
        UUID newTeamId = request.teamId() != null ? request.teamId() : oldTeamId;
        UUID newAssigneeId = request.assigneeId();
        boolean teamChanged = !Objects.equals(newTeamId, oldTeamId);
        boolean assigneeChanged = !Objects.equals(newAssigneeId, oldAssigneeId);
        if (!teamChanged && !assigneeChanged) {
            return read.assemble(ticket, actor);
        }
        if (teamChanged) {
            teams.findById(newTeamId).filter(Team::isActive)
                    .orElseThrow(() -> ApiException.validation("teamId", "Choose an active team."));
        }
        if (newAssigneeId != null) {
            if (newTeamId == null) {
                throw ApiException.validation("teamId", "Choose a team for this ticket first.");
            }
            requireAssignable(newAssigneeId, newTeamId);
        } else if (ticket.getStatus() == TicketStatus.IN_PROGRESS || ticket.getStatus() == TicketStatus.WAITING_FOR_USER) {
            throw ApiException.businessRule(
                    "A ticket that is being worked on needs an assignee. Choose a person, or change the status first.");
        }

        TicketStatus statusBefore = ticket.getStatus();
        if (teamChanged) {
            ticket.moveToTeam(newTeamId, now);
        }
        if (assigneeChanged) {
            ticket.assignTo(newAssigneeId, now);
        }
        TicketStatus statusAfter = newAssigneeId == null
                ? statusBefore
                : TicketWorkflow.statusAfterAssignment(statusBefore).orElse(statusBefore);
        if (statusAfter != statusBefore) {
            ticket.applyStatus(statusAfter, now);
        }
        tickets.saveAndFlush(ticket);

        TicketRef ref = TicketRef.of(ticket);
        int step = 0;
        if (teamChanged) {
            Map<String, String> details = new LinkedHashMap<>();
            details.put("from", teamName(oldTeamId));
            details.put("to", teamName(newTeamId));
            putIfPresent(details, "reason", reason);
            history.record(id, ticket.getTicketNumber(), TicketEventType.TEAM_CHANGED, actor.getId(),
                    "Moved from team " + teamName(oldTeamId) + " to " + teamName(newTeamId), details, after(now, step++));
        }
        if (assigneeChanged) {
            Map<String, String> details = new LinkedHashMap<>();
            Set<UUID> involved = new HashSet<>();
            involved.add(actor.getId());
            if (oldAssigneeId != null) {
                involved.add(oldAssigneeId);
            }
            if (newAssigneeId != null) {
                involved.add(newAssigneeId);
            }
            Map<UUID, UserRef> people = refs.users(involved, actor);
            String from = oldAssigneeId == null ? null : name(people, oldAssigneeId);
            String to = newAssigneeId == null ? null : name(people, newAssigneeId);
            putIfPresent(details, "from", from);
            putIfPresent(details, "to", to);
            putIfPresent(details, "reason", reason);
            TicketEventType type = newAssigneeId == null
                    ? TicketEventType.UNASSIGNED
                    : oldAssigneeId == null ? TicketEventType.ASSIGNED : TicketEventType.REASSIGNED;
            String summary = newAssigneeId == null
                    ? "Returned to the team queue"
                    : oldAssigneeId == null ? "Assigned to " + to : "Reassigned from " + from + " to " + to;
            history.record(id, ticket.getTicketNumber(), type, actor.getId(), summary, details, after(now, step++));
        }
        publisher.publishEvent(new TicketAssignmentChangedEvent(ref, actor.getId(), now, oldAssigneeId, oldTeamId));
        if (statusAfter != statusBefore) {
            history.record(id, ticket.getTicketNumber(), TicketEventType.STATUS_CHANGED, actor.getId(),
                    "Status changed from " + TicketWorkflow.label(statusBefore) + " to "
                            + TicketWorkflow.label(statusAfter),
                    Map.of("from", statusBefore.name(), "to", statusAfter.name()), after(now, step));
            publisher.publishEvent(new TicketStatusChangedEvent(ref, actor.getId(), now, statusBefore, statusAfter,
                    false));
        }
        return read.assemble(ticket, actor);
    }

    /** An agent takes an unassigned ticket of a queue they work in. Two agents racing: the second gets 409. */
    @Transactional
    public TicketDetail accept(AppUser actor, UUID id) {
        Ticket ticket = read.loadVisible(id, actor);
        if (!actor.has(Permission.TICKET_ASSIGN_SELF) || !TicketVisibility.isStaffFor(actor, ticket)) {
            throw ApiException.forbidden("You cannot take this ticket.");
        }
        if (!ticket.getStatus().isOpen()) {
            throw ApiException.businessRule("A resolved or closed ticket cannot be taken.");
        }
        if (ticket.getAssigneeId() != null) {
            throw ApiException.conflict("This ticket is already assigned to someone.");
        }
        Instant now = clock.instant();
        TicketStatus statusBefore = ticket.getStatus();
        UUID oldTeamId = ticket.getTeamId();
        ticket.assignTo(actor.getId(), now);
        TicketStatus statusAfter = TicketWorkflow.statusAfterAssignment(statusBefore).orElse(statusBefore);
        if (statusAfter != statusBefore) {
            ticket.applyStatus(statusAfter, now);
        }
        tickets.saveAndFlush(ticket);

        history.record(id, ticket.getTicketNumber(), TicketEventType.ASSIGNED, actor.getId(),
                "Taken by " + actor.getDisplayName(), Map.of("to", actor.getDisplayName()), now);
        TicketRef ref = TicketRef.of(ticket);
        publisher.publishEvent(new TicketAssignmentChangedEvent(ref, actor.getId(), now, null, oldTeamId));
        if (statusAfter != statusBefore) {
            history.record(id, ticket.getTicketNumber(), TicketEventType.STATUS_CHANGED, actor.getId(),
                    "Status changed from " + TicketWorkflow.label(statusBefore) + " to "
                            + TicketWorkflow.label(statusAfter),
                    Map.of("from", statusBefore.name(), "to", statusAfter.name()), after(now, 1));
            publisher.publishEvent(new TicketStatusChangedEvent(ref, actor.getId(), now, statusBefore, statusAfter,
                    false));
        }
        return read.assemble(ticket, actor);
    }

    // ---- comments -----------------------------------------------------------------------------

    @Transactional
    public Outcome<TicketComment> addComment(AppUser actor, UUID ticketId, CreateCommentRequest request,
                                             String idempotencyHeader) {
        Ticket ticket = read.loadVisible(ticketId, actor);
        String key = IdempotencyService.validate(idempotencyHeader);
        if (key != null) {
            Optional<UUID> existing = idempotency.lockAndFind(actor.getId(), OP_COMMENT, key);
            if (existing.isPresent()) {
                TicketComment original = read.findComment(ticket, existing.get(), actor).orElseThrow(() ->
                        ApiException.conflict("This Idempotency-Key was already used for a different request."));
                return new Outcome<>(original, true);
            }
        }
        CommentVisibility visibility = request.visibility();
        if (visibility == CommentVisibility.PUBLIC) {
            require(actor, Permission.TICKET_COMMENT_PUBLIC);
        } else if (!TicketVisibility.canSeeInternal(actor, ticket)) {
            throw ApiException.forbidden("You cannot add internal notes to this ticket.");
        }
        TicketRules.assertCommentable(ticket.getStatus());
        String body = TicketFieldRules.comment(request.body());
        boolean aiAssisted = Boolean.TRUE.equals(request.aiAssisted());
        Instant now = clock.instant();

        TicketStatus before = ticket.getStatus();
        StoredComment stored = storeComment(ticket, actor, body, visibility, aiAssisted, true, now);
        TicketStatus statusAfter = stored.plan().statusAfter();
        boolean statusChanged = statusAfter != before;
        if (statusChanged) {
            ticket.applyStatus(statusAfter, now);
        }
        if (statusChanged || stored.plan().firstStaffResponse()) {
            tickets.saveAndFlush(ticket);
        } else {
            touch(ticket.getId(), now); // a plain comment must not fail because someone else touched the ticket
        }
        announceComment(ticket, actor, stored, visibility, now);
        if (statusChanged) {
            history.record(ticketId, ticket.getTicketNumber(), TicketEventType.STATUS_CHANGED, actor.getId(),
                    "Status changed from " + TicketWorkflow.label(before) + " to " + TicketWorkflow.label(statusAfter),
                    Map.of("from", before.name(), "to", statusAfter.name()), after(now, 1));
            publisher.publishEvent(new TicketStatusChangedEvent(TicketRef.of(ticket), actor.getId(), now, before,
                    statusAfter, false));
        }
        if (key != null) {
            idempotency.remember(actor.getId(), OP_COMMENT, key, stored.id(), now);
        }
        UserRef author = new UserRef(actor.getId(), actor.getDisplayName(),
                actor.canSeeEmails() ? actor.getEmail() : null);
        return new Outcome<>(new TicketComment(stored.id(), author, body, visibility, aiAssisted, now), false);
    }

    private record StoredComment(UUID id, boolean byRequester, TicketRules.CommentPlan plan) {}

    /** Inserts the comment and, when it is the first staff answer, stamps the ticket. The caller saves the ticket. */
    private StoredComment storeComment(Ticket ticket, AppUser actor, String body, CommentVisibility visibility,
                                       boolean aiAssisted, boolean applyReplyRule, Instant now) {
        boolean byRequester = actor.getId().equals(ticket.getRequesterId());
        TicketRules.CommentPlan plan = TicketRules.planComment(ticket.getStatus(), visibility, byRequester,
                ticket.getFirstResponseAt() != null, applyReplyRule);
        UUID commentId = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO ticket_comments (id, ticket_id, author_id, body, visibility, ai_assisted, created_at)
                        VALUES (:id, :ticket, :author, :body, :visibility, :ai, :at)
                        """)
                .param("id", commentId)
                .param("ticket", ticket.getId())
                .param("author", actor.getId())
                .param("body", body)
                .param("visibility", visibility.name())
                .param("ai", aiAssisted)
                .param("at", Jdbc.ts(now))
                .update();
        if (plan.firstStaffResponse()) {
            ticket.markFirstResponse(now, now);
        }
        return new StoredComment(commentId, byRequester, plan);
    }

    private void announceComment(Ticket ticket, AppUser actor, StoredComment stored, CommentVisibility visibility,
                                 Instant at) {
        boolean internal = visibility == CommentVisibility.INTERNAL;
        history.record(ticket.getId(), ticket.getTicketNumber(),
                internal ? TicketEventType.INTERNAL_NOTE_ADDED : TicketEventType.COMMENT_ADDED, actor.getId(),
                visibility, internal ? "Internal note added" : "Comment added",
                Map.of("commentId", stored.id().toString()), at);
        publisher.publishEvent(new TicketCommentAddedEvent(TicketRef.of(ticket), actor.getId(), at, stored.id(),
                visibility, stored.byRequester(), stored.plan().firstStaffResponse()));
    }

    private void touch(UUID ticketId, Instant now) {
        jdbc.sql("UPDATE tickets SET updated_at = :now WHERE id = :id AND updated_at < :now")
                .param("now", Jdbc.ts(now))
                .param("id", ticketId)
                .update();
    }

    // ---- links --------------------------------------------------------------------------------

    @Transactional
    public TicketDetail addLink(AppUser actor, UUID ticketId, LinkTicketRequest request) {
        Ticket ticket = read.loadVisible(ticketId, actor);
        requireEditable(actor, ticket);
        UUID otherId = request.relatedTicketId();
        if (ticketId.equals(otherId)) {
            throw ApiException.validation("relatedTicketId", "A ticket cannot be linked to itself.");
        }
        Ticket other;
        try {
            other = read.loadVisible(otherId, actor);
        } catch (ApiException e) {
            throw ApiException.validation("relatedTicketId", "Choose an existing ticket that you are allowed to see.");
        }
        if (linkExists(ticketId, otherId)) {
            throw ApiException.conflict("These tickets are already linked.");
        }
        Instant now = clock.instant();
        jdbc.sql("""
                        INSERT INTO ticket_links (ticket_id, related_ticket_id, link_type, created_by, created_at)
                        VALUES (:ticket, :related, :type, :by, :at)
                        """)
                .param("ticket", ticketId)
                .param("related", otherId)
                .param("type", request.linkType().name())
                .param("by", actor.getId())
                .param("at", Jdbc.ts(now))
                .update();
        String type = request.linkType().name().toLowerCase(Locale.ROOT);
        history.record(ticketId, ticket.getTicketNumber(), TicketEventType.LINK_ADDED, actor.getId(),
                "Linked to " + other.getTicketNumber() + " (" + type + ")",
                Map.of("relatedTicket", other.getTicketNumber(), "type", request.linkType().name()), now);
        history.record(otherId, other.getTicketNumber(), TicketEventType.LINK_ADDED, actor.getId(),
                "Linked from " + ticket.getTicketNumber() + " (" + type + ")",
                Map.of("relatedTicket", ticket.getTicketNumber(), "type", request.linkType().name()), now);
        publisher.publishEvent(new TicketFieldsUpdatedEvent(TicketRef.of(ticket), actor.getId(), now, Set.of("links")));
        return read.assemble(ticket, actor);
    }

    @Transactional
    public void removeLink(AppUser actor, UUID ticketId, UUID relatedTicketId) {
        Ticket ticket = read.loadVisible(ticketId, actor);
        requireEditable(actor, ticket);
        int removed = jdbc.sql("""
                        DELETE FROM ticket_links
                         WHERE (ticket_id = :a AND related_ticket_id = :b) OR (ticket_id = :b AND related_ticket_id = :a)
                        """)
                .param("a", ticketId)
                .param("b", relatedTicketId)
                .update();
        if (removed == 0) {
            throw ApiException.notFound("Link");
        }
        Instant now = clock.instant();
        String otherNumber = jdbc.sql("SELECT ticket_number FROM tickets WHERE id = :id")
                .param("id", relatedTicketId).query(String.class).optional().orElse("?");
        history.record(ticketId, ticket.getTicketNumber(), TicketEventType.LINK_REMOVED, actor.getId(),
                "Link to " + otherNumber + " removed", Map.of("relatedTicket", otherNumber), now);
        history.record(relatedTicketId, otherNumber, TicketEventType.LINK_REMOVED, actor.getId(),
                "Link to " + ticket.getTicketNumber() + " removed", Map.of("relatedTicket", ticket.getTicketNumber()), now);
        publisher.publishEvent(new TicketFieldsUpdatedEvent(TicketRef.of(ticket), actor.getId(), now, Set.of("links")));
    }

    private boolean linkExists(UUID a, UUID b) {
        return Boolean.TRUE.equals(jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM ticket_links
                                        WHERE (ticket_id = :a AND related_ticket_id = :b)
                                           OR (ticket_id = :b AND related_ticket_id = :a))
                        """)
                .param("a", a)
                .param("b", b)
                .query(Boolean.class)
                .single());
    }

    // ---- helpers ------------------------------------------------------------------------------

    private static void require(AppUser actor, Permission permission) {
        if (!actor.has(permission)) {
            throw ApiException.forbidden("You are not allowed to do this.");
        }
    }

    private static void requireNotClosed(Ticket ticket) {
        if (ticket.getStatus().isTerminal()) {
            throw ApiException.businessRule("A closed ticket cannot be changed. Please open a new request.");
        }
    }

    private static void requireEditable(AppUser actor, Ticket ticket) {
        if (!actor.has(Permission.TICKET_EDIT) || !TicketVisibility.isStaffFor(actor, ticket)) {
            throw ApiException.forbidden("You are not allowed to change this ticket.");
        }
        requireNotClosed(ticket);
    }

    private TicketCategory activeCategory(UUID categoryId, TicketType type) {
        TicketCategory category = categories.findById(categoryId)
                .filter(TicketCategory::isActive)
                .orElseThrow(() -> ApiException.validation("categoryId", "Choose a category from the list."));
        if (!category.accepts(type)) {
            throw ApiException.validation("categoryId", "This category is not available for "
                    + (type == TicketType.INCIDENT ? "incidents." : "service requests."));
        }
        return category;
    }

    /** The person must be able to work on tickets of the team: active, an agent, lead or admin, and a team member. */
    private void requireAssignable(UUID assigneeId, UUID teamId) {
        User user = users.findById(assigneeId)
                .orElseThrow(() -> ApiException.validation("assigneeId", "Choose a person from the list."));
        if (!user.isActive()) {
            throw ApiException.validation("assigneeId", "This person's account is disabled.");
        }
        Set<Role> roles = user.getRoles();
        boolean staff = roles.contains(Role.AGENT) || roles.contains(Role.TEAM_LEAD) || roles.contains(Role.ADMIN);
        if (!staff) {
            throw ApiException.validation("assigneeId",
                    "Tickets can only be assigned to agents, team leads and administrators.");
        }
        boolean member = Boolean.TRUE.equals(jdbc.sql(
                        "SELECT EXISTS (SELECT 1 FROM team_memberships WHERE team_id = :team AND user_id = :user)")
                .param("team", teamId)
                .param("user", assigneeId)
                .query(Boolean.class)
                .single());
        if (!member && !roles.contains(Role.ADMIN)) {
            throw ApiException.validation("assigneeId", "This person is not a member of the team.");
        }
    }

    private String categoryName(UUID id) {
        CategoryRef ref = refs.categories(List.of(id)).get(id);
        return ref == null ? "?" : ref.name();
    }

    private String teamName(UUID id) {
        if (id == null) {
            return "no team";
        }
        TeamRef ref = refs.teams(List.of(id)).get(id);
        return ref == null ? "?" : ref.name();
    }

    private static String name(Map<UUID, UserRef> people, UUID id) {
        UserRef ref = people.get(id);
        return ref == null ? "?" : ref.displayName();
    }

    private static void putIfPresent(Map<String, String> details, String key, String value) {
        if (value != null && !value.isBlank()) {
            details.put(key, value);
        }
    }

    private static TicketEventType eventTypeFor(TicketStatus to) {
        return switch (to) {
            case RESOLVED -> TicketEventType.RESOLVED;
            case CLOSED -> TicketEventType.CLOSED;
            case REOPENED -> TicketEventType.REOPENED;
            default -> TicketEventType.STATUS_CHANGED;
        };
    }

    private static Instant after(Instant now, int steps) {
        return now.plusNanos(ONE_MICRO * steps);
    }

    private static String pretty(Enum<?> value) {
        String text = value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
