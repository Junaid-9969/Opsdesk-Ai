package com.opsdesk.notifications.plan;

import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.event.TicketAssignmentChangedEvent;
import com.opsdesk.tickets.event.TicketAttachmentChangedEvent;
import com.opsdesk.tickets.event.TicketCommentAddedEvent;
import com.opsdesk.tickets.event.TicketCreatedEvent;
import com.opsdesk.tickets.event.TicketDomainEvent;
import com.opsdesk.tickets.event.TicketFieldsUpdatedEvent;
import com.opsdesk.tickets.event.TicketPriorityChangedEvent;
import com.opsdesk.tickets.event.TicketRef;
import com.opsdesk.tickets.event.TicketSlaEvent;
import com.opsdesk.tickets.event.TicketStatusChangedEvent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Decides who is told what after a ticket event. Pure: the people involved are passed in, nothing is read or written.
 * The rules are documented as a matrix in {@code docs/notifications.md}.
 *
 * <ul>
 *   <li>The person who caused the change is never notified about it, and neither is anyone whose account is disabled.
 *   <li>Nobody receives two notifications for one event; the first rule that names a person wins.
 *   <li>The requester never hears about internal notes, internal attachments or SLA clocks.
 *   <li>Texts name the ticket (number, title) and statuses, never the text of a comment.
 * </ul>
 */
public final class NotificationPlanner {

    private NotificationPlanner() {}

    // ---- notifications ------------------------------------------------------------------------

    public static List<PlannedNotification> plan(TicketDomainEvent event, People people) {
        Out out = new Out(event, people);
        if (event instanceof TicketCreatedEvent e) {
            created(e, out);
        } else if (event instanceof TicketAssignmentChangedEvent e) {
            assignment(e, out);
        } else if (event instanceof TicketCommentAddedEvent e) {
            comment(e, out);
        } else if (event instanceof TicketStatusChangedEvent e) {
            status(e, out);
        } else if (event instanceof TicketSlaEvent e) {
            sla(e, out);
        }
        return out.result();
    }

    private static void created(TicketCreatedEvent e, Out out) {
        TicketRef t = e.ticket();
        for (UUID staff : sorted(out.people.teamStaff())) {
            out.add(staff, NotificationType.TICKET_CREATED, "New ticket " + t.number() + ": " + t.title(),
                    "A new " + NotificationText.priority(e.priority()).toLowerCase(java.util.Locale.ROOT) + " priority "
                            + NotificationText.type(e.ticketType()) + " is waiting for triage.",
                    "created");
        }
    }

    private static void assignment(TicketAssignmentChangedEvent e, Out out) {
        if (!e.assigneeChanged()) {
            return; // a team change alone only refreshes open screens
        }
        TicketRef t = e.ticket();
        UUID now = t.assigneeId();
        UUID before = e.previousAssigneeId();
        long at = e.occurredAt().toEpochMilli();
        if (now != null) {
            boolean first = before == null;
            out.add(now, first ? NotificationType.TICKET_ASSIGNED : NotificationType.TICKET_REASSIGNED,
                    "Ticket " + t.number() + (first ? " was assigned to you" : " was reassigned to you"), t.title(),
                    "to:" + now + ":" + at);
        }
        if (before != null) {
            out.add(before, NotificationType.TICKET_REASSIGNED, "Ticket " + t.number() + " is no longer assigned to you",
                    now == null ? "It is now unassigned." : "It was reassigned to a colleague.", "from:" + before + ":" + at);
        }
        if (before == null && now != null) {
            out.add(t.requesterId(), NotificationType.TICKET_ASSIGNED, "Ticket " + t.number() + " has an assignee",
                    "An agent has picked up your request: " + t.title(), "first:" + now + ":" + at);
        }
    }

    private static void comment(TicketCommentAddedEvent e, Out out) {
        TicketRef t = e.ticket();
        String cause = e.commentId().toString();
        if (e.visibility() == CommentVisibility.INTERNAL) {
            out.addAll(responsibleStaff(t, out.people), NotificationType.COMMENT_ADDED, "Internal note on " + t.number(),
                    "A colleague added an internal note to: " + t.title(), cause);
        } else if (e.byRequester()) {
            out.addAll(responsibleStaff(t, out.people), NotificationType.COMMENT_ADDED, "New reply on " + t.number(),
                    "The requester replied on: " + t.title(), cause);
        } else {
            out.add(t.requesterId(), NotificationType.AGENT_RESPONSE, "New response on your ticket " + t.number(),
                    "Support replied to: " + t.title(), cause);
            out.add(t.assigneeId(), NotificationType.COMMENT_ADDED, "New comment on " + t.number(),
                    "A colleague commented on: " + t.title(), cause);
        }
    }

    private static void status(TicketStatusChangedEvent e, Out out) {
        if (e.automatic() && e.actorId() != null) {
            return; // a side effect of what a person did; that action's own event already notifies
        }
        TicketRef t = e.ticket();
        String cause = e.to() + ":" + e.occurredAt().toEpochMilli();
        String change = "Status changed from " + NotificationText.status(e.from()) + " to " + NotificationText.status(e.to()) + ".";
        if (e.to() == TicketStatus.REOPENED && !e.automatic()) {
            out.addAll(responsibleStaff(t, out.people), NotificationType.TICKET_REOPENED, "Ticket " + t.number() + " was reopened",
                    t.title(), cause);
        }
        if (e.to() == TicketStatus.RESOLVED) {
            out.add(t.requesterId(), NotificationType.TICKET_RESOLVED, "Ticket " + t.number() + " was resolved",
                    "Please confirm that it works for you: " + t.title(), cause);
        } else {
            out.add(t.requesterId(), NotificationType.STATUS_CHANGED, "Ticket " + t.number() + " is now "
                    + NotificationText.status(e.to()).toLowerCase(java.util.Locale.ROOT), change, cause);
        }
        if (!e.automatic()) {
            out.add(t.assigneeId(), NotificationType.STATUS_CHANGED, "Ticket " + t.number() + " is now "
                    + NotificationText.status(e.to()).toLowerCase(java.util.Locale.ROOT), change, cause);
        }
    }

    private static void sla(TicketSlaEvent e, Out out) {
        TicketRef t = e.ticket();
        String clock = NotificationText.clock(e.clock());
        String cause = e.kind() + ":" + e.clock() + ":" + e.dueAt().toEpochMilli();
        if (e.kind() == TicketSlaEvent.Kind.WARNING) {
            out.addAll(responsibleStaff(t, out.people), NotificationType.SLA_WARNING, "SLA at risk: " + t.number(),
                    "The " + clock + " target is close to its deadline: " + t.title(), cause);
        } else {
            out.add(t.assigneeId(), NotificationType.SLA_BREACHED, "SLA breached: " + t.number(),
                    "The " + clock + " target was missed: " + t.title(), cause);
            out.addAll(sorted(out.people.teamLeads()), NotificationType.SLA_BREACHED, "SLA breached: " + t.number(),
                    "The " + clock + " target was missed: " + t.title(), cause);
        }
    }

    /** The assignee, or the team's leads while nobody (active) is assigned. */
    static List<UUID> responsibleStaff(TicketRef ticket, People people) {
        if (people.isActive(ticket.assigneeId())) {
            return List.of(ticket.assigneeId());
        }
        return sorted(people.teamLeads());
    }

    private static List<UUID> sorted(Collection<UUID> ids) {
        List<UUID> list = new ArrayList<>(ids);
        list.sort(null);
        return list;
    }

    // ---- live updates -------------------------------------------------------------------------

    /** Which open browser tabs should refresh, and why. Content free; the requester is left out of staff-only changes. */
    public static Optional<LiveUpdate> live(TicketDomainEvent event, People people) {
        TicketRef t = event.ticket();
        Set<UUID> to = new LinkedHashSet<>();
        LiveUpdate.Change change;
        boolean requesterMaySee = true;
        if (event instanceof TicketCreatedEvent) {
            change = LiveUpdate.Change.CREATED;
        } else if (event instanceof TicketStatusChangedEvent) {
            change = LiveUpdate.Change.STATUS;
        } else if (event instanceof TicketAssignmentChangedEvent e) {
            change = LiveUpdate.Change.ASSIGNMENT;
            to.add(e.previousAssigneeId());
        } else if (event instanceof TicketCommentAddedEvent e) {
            change = LiveUpdate.Change.COMMENT;
            requesterMaySee = e.visibility() == CommentVisibility.PUBLIC;
        } else if (event instanceof TicketFieldsUpdatedEvent || event instanceof TicketPriorityChangedEvent) {
            change = LiveUpdate.Change.FIELDS;
        } else if (event instanceof TicketSlaEvent) {
            change = LiveUpdate.Change.SLA;
            requesterMaySee = false;
        } else if (event instanceof TicketAttachmentChangedEvent e) {
            change = LiveUpdate.Change.ATTACHMENT;
            requesterMaySee = !e.internal();
        } else {
            return Optional.empty();
        }
        if (requesterMaySee) {
            to.add(t.requesterId());
        }
        to.add(t.assigneeId());
        to.addAll(people.teamStaff());
        to.removeIf(id -> !people.isActive(id));
        return to.isEmpty() ? Optional.empty() : Optional.of(new LiveUpdate(t.id(), t.number(), change, to));
    }

    // ---- collector ----------------------------------------------------------------------------

    private static final class Out {
        final TicketDomainEvent event;
        final People people;
        final Map<UUID, PlannedNotification> byUser = new LinkedHashMap<>();

        Out(TicketDomainEvent event, People people) {
            this.event = event;
            this.people = people;
        }

        void add(UUID user, NotificationType type, String title, String body, String cause) {
            if (user == null || user.equals(event.actorId()) || !people.isActive(user) || byUser.containsKey(user)) {
                return;
            }
            String key = com.opsdesk.common.util.Texts.truncate(type + ":" + event.ticket().id() + ":" + cause, 160);
            byUser.put(user, new PlannedNotification(user, type, NotificationText.title(title), NotificationText.body(body), key));
        }

        void addAll(Collection<UUID> users, NotificationType type, String title, String body, String cause) {
            for (UUID user : users) {
                add(user, type, title, body, cause);
            }
        }

        List<PlannedNotification> result() {
            return List.copyOf(byUser.values());
        }
    }
}
