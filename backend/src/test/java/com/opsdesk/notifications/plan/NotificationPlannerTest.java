package com.opsdesk.notifications.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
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
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationPlannerTest {

    private static final UUID TICKET = UUID.fromString("00000000-0000-4000-8000-0000000000aa");
    private static final UUID TEAM = UUID.fromString("00000000-0000-4000-8000-0000000000bb");
    private static final UUID REQUESTER = UUID.fromString("10000000-0000-4000-8000-000000000001");
    private static final UUID ASSIGNEE = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID OTHER_AGENT = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final UUID LEAD_A = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID LEAD_B = UUID.fromString("30000000-0000-4000-8000-000000000002");
    private static final UUID PREVIOUS = UUID.fromString("20000000-0000-4000-8000-000000000003");
    private static final UUID DISABLED = UUID.fromString("20000000-0000-4000-8000-000000000009");
    private static final Instant AT = Instant.parse("2026-11-08T10:15:30Z");

    private static final People PEOPLE = new People(
            Set.of(REQUESTER, ASSIGNEE, OTHER_AGENT, LEAD_A, LEAD_B, PREVIOUS),
            Set.of(ASSIGNEE, OTHER_AGENT, LEAD_A, LEAD_B),
            Set.of(LEAD_A, LEAD_B));

    private static TicketRef ticket(UUID assignee) {
        return new TicketRef(TICKET, "OPS-000042", "Printer on floor 3 is jammed", REQUESTER, assignee, TEAM);
    }

    private static TicketRef ticket(UUID requester, UUID assignee, String title) {
        return new TicketRef(TICKET, "OPS-000042", title, requester, assignee, TEAM);
    }

    private static Map<UUID, PlannedNotification> plan(TicketDomainEvent event) {
        return plan(event, PEOPLE);
    }

    private static Map<UUID, PlannedNotification> plan(TicketDomainEvent event, People people) {
        Map<UUID, PlannedNotification> result = new HashMap<>();
        for (PlannedNotification n : NotificationPlanner.plan(event, people)) {
            assertEquals(null, result.put(n.userId(), n), "one notification per person and event");
        }
        return result;
    }

    private static TicketStatusChangedEvent status(UUID actor, TicketStatus from, TicketStatus to, boolean automatic, UUID assignee) {
        return new TicketStatusChangedEvent(ticket(assignee), actor, AT, from, to, automatic);
    }

    private static TicketCommentAddedEvent comment(UUID actor, CommentVisibility visibility, boolean byRequester, UUID assignee) {
        return new TicketCommentAddedEvent(ticket(assignee), actor, AT, UUID.randomUUID(), visibility, byRequester, false);
    }

    private static TicketSlaEvent sla(TicketSlaEvent.Kind kind, TicketSlaEvent.Clock clock, UUID assignee) {
        return new TicketSlaEvent(ticket(assignee), AT, kind, clock, AT.plusSeconds(600));
    }

    // ---- created ------------------------------------------------------------------------------

    @Test
    void aNewTicketAlertsTheTeamStaffButNotTheRequester() {
        Map<UUID, PlannedNotification> out = plan(new TicketCreatedEvent(ticket(null), REQUESTER, AT, TicketType.INCIDENT, Priority.HIGH));
        assertEquals(Set.of(ASSIGNEE, OTHER_AGENT, LEAD_A, LEAD_B), out.keySet());
        assertTrue(out.values().stream().allMatch(n -> n.type() == NotificationType.TICKET_CREATED));
        assertEquals("New ticket OPS-000042: Printer on floor 3 is jammed", out.get(LEAD_A).title());
        assertEquals("A new high priority incident is waiting for triage.", out.get(LEAD_A).body());
    }

    @Test
    void theActorIsNeverNotifiedAboutTheirOwnAction() {
        Map<UUID, PlannedNotification> out = plan(new TicketCreatedEvent(ticket(null), OTHER_AGENT, AT, TicketType.SERVICE_REQUEST, Priority.LOW));
        assertFalse(out.containsKey(OTHER_AGENT));
        assertEquals(3, out.size());
    }

    @Test
    void aTeamWithoutActiveStaffNotifiesNobody() {
        People empty = new People(Set.of(REQUESTER), Set.of(), Set.of());
        assertEquals(0, plan(new TicketCreatedEvent(ticket(null), REQUESTER, AT, TicketType.INCIDENT, Priority.LOW), empty).size());
    }

    @Test
    void disabledPeopleAreNeverNotified() {
        People withDisabledStaff = new People(Set.of(REQUESTER, ASSIGNEE), Set.of(ASSIGNEE, DISABLED), Set.of(DISABLED));
        Map<UUID, PlannedNotification> out = plan(new TicketCreatedEvent(ticket(null), REQUESTER, AT, TicketType.INCIDENT, Priority.LOW), withDisabledStaff);
        assertEquals(Set.of(ASSIGNEE), out.keySet());
    }

    // ---- assignment ---------------------------------------------------------------------------

    @Test
    void theFirstAssigneeAndTheRequesterAreToldWhenSomeoneTakesTheTicket() {
        Map<UUID, PlannedNotification> out = plan(new TicketAssignmentChangedEvent(ticket(ASSIGNEE), OTHER_AGENT, AT, null, TEAM));
        assertEquals(Set.of(ASSIGNEE, REQUESTER), out.keySet());
        assertEquals(NotificationType.TICKET_ASSIGNED, out.get(ASSIGNEE).type());
        assertEquals(NotificationType.TICKET_ASSIGNED, out.get(REQUESTER).type());
        assertEquals("Ticket OPS-000042 was assigned to you", out.get(ASSIGNEE).title());
    }

    @Test
    void takingATicketYourselfOnlyTellsTheRequester() {
        Map<UUID, PlannedNotification> out = plan(new TicketAssignmentChangedEvent(ticket(ASSIGNEE), ASSIGNEE, AT, null, TEAM));
        assertEquals(Set.of(REQUESTER), out.keySet());
    }

    @Test
    void reassigningTellsTheNewAndThePreviousAssigneeButNotTheRequester() {
        Map<UUID, PlannedNotification> out = plan(new TicketAssignmentChangedEvent(ticket(ASSIGNEE), LEAD_A, AT, PREVIOUS, TEAM));
        assertEquals(Set.of(ASSIGNEE, PREVIOUS), out.keySet());
        assertEquals(NotificationType.TICKET_REASSIGNED, out.get(ASSIGNEE).type());
        assertEquals("Ticket OPS-000042 was reassigned to you", out.get(ASSIGNEE).title());
        assertEquals(NotificationType.TICKET_REASSIGNED, out.get(PREVIOUS).type());
        assertEquals("Ticket OPS-000042 is no longer assigned to you", out.get(PREVIOUS).title());
        assertEquals("It was reassigned to a colleague.", out.get(PREVIOUS).body());
    }

    @Test
    void unassigningOnlyTellsThePreviousAssignee() {
        Map<UUID, PlannedNotification> out = plan(new TicketAssignmentChangedEvent(ticket(null), LEAD_A, AT, PREVIOUS, TEAM));
        assertEquals(Set.of(PREVIOUS), out.keySet());
        assertEquals("It is now unassigned.", out.get(PREVIOUS).body());
    }

    @Test
    void aTeamChangeAloneCreatesNoNotification() {
        UUID oldTeam = UUID.randomUUID();
        assertEquals(0, plan(new TicketAssignmentChangedEvent(ticket(ASSIGNEE), LEAD_A, AT, ASSIGNEE, oldTeam)).size());
    }

    @Test
    void aRequesterWhoIsAlsoTheNewAssigneeGetsOneNotification() {
        TicketRef selfAssigned = ticket(ASSIGNEE, ASSIGNEE, "Laptop battery");
        Map<UUID, PlannedNotification> out = plan(new TicketAssignmentChangedEvent(selfAssigned, LEAD_A, AT, null, TEAM));
        assertEquals(Set.of(ASSIGNEE), out.keySet());
        assertEquals(NotificationType.TICKET_ASSIGNED, out.get(ASSIGNEE).type());
    }

    // ---- comments -----------------------------------------------------------------------------

    @Test
    void aReplyByTheRequesterTellsTheAssignee() {
        Map<UUID, PlannedNotification> out = plan(comment(REQUESTER, CommentVisibility.PUBLIC, true, ASSIGNEE));
        assertEquals(Set.of(ASSIGNEE), out.keySet());
        assertEquals(NotificationType.COMMENT_ADDED, out.get(ASSIGNEE).type());
    }

    @Test
    void aReplyOnAnUnassignedTicketTellsTheTeamLeads() {
        Map<UUID, PlannedNotification> out = plan(comment(REQUESTER, CommentVisibility.PUBLIC, true, null));
        assertEquals(Set.of(LEAD_A, LEAD_B), out.keySet());
    }

    @Test
    void aPublicAnswerByStaffTellsTheRequesterAndAnotherAssignee() {
        Map<UUID, PlannedNotification> out = plan(comment(OTHER_AGENT, CommentVisibility.PUBLIC, false, ASSIGNEE));
        assertEquals(Set.of(REQUESTER, ASSIGNEE), out.keySet());
        assertEquals(NotificationType.AGENT_RESPONSE, out.get(REQUESTER).type());
        assertEquals(NotificationType.COMMENT_ADDED, out.get(ASSIGNEE).type());
    }

    @Test
    void anAnswerByTheAssigneeOnlyTellsTheRequester() {
        Map<UUID, PlannedNotification> out = plan(comment(ASSIGNEE, CommentVisibility.PUBLIC, false, ASSIGNEE));
        assertEquals(Set.of(REQUESTER), out.keySet());
    }

    @Test
    void anInternalNoteNeverReachesTheRequester() {
        Map<UUID, PlannedNotification> out = plan(comment(OTHER_AGENT, CommentVisibility.INTERNAL, false, ASSIGNEE));
        assertEquals(Set.of(ASSIGNEE), out.keySet());
        assertFalse(out.containsKey(REQUESTER));
        assertTrue(out.get(ASSIGNEE).title().startsWith("Internal note on"));

        Map<UUID, PlannedNotification> unassigned = plan(comment(OTHER_AGENT, CommentVisibility.INTERNAL, false, null));
        assertEquals(Set.of(LEAD_A, LEAD_B), unassigned.keySet());
    }

    @Test
    void aDisabledAssigneeDoesNotSwallowTheAlertTheLeadsGetIt() {
        People people = new People(Set.of(REQUESTER, LEAD_A), Set.of(LEAD_A), Set.of(LEAD_A));
        Map<UUID, PlannedNotification> out = plan(comment(REQUESTER, CommentVisibility.PUBLIC, true, DISABLED), people);
        assertEquals(Set.of(LEAD_A), out.keySet());
    }

    // ---- status -------------------------------------------------------------------------------

    @Test
    void aStatusChangeTellsTheRequesterAndTheAssignee() {
        Map<UUID, PlannedNotification> out = plan(status(LEAD_A, TicketStatus.TRIAGED, TicketStatus.IN_PROGRESS, false, ASSIGNEE));
        assertEquals(Set.of(REQUESTER, ASSIGNEE), out.keySet());
        assertEquals(NotificationType.STATUS_CHANGED, out.get(REQUESTER).type());
        assertEquals("Ticket OPS-000042 is now in progress", out.get(REQUESTER).title());
        assertEquals("Status changed from Triaged to In progress.", out.get(REQUESTER).body());
    }

    @Test
    void resolvingGivesTheRequesterATicketResolvedNotificationInsteadOfAStatusChange() {
        Map<UUID, PlannedNotification> out = plan(status(ASSIGNEE, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, false, ASSIGNEE));
        assertEquals(Set.of(REQUESTER), out.keySet());
        assertEquals(NotificationType.TICKET_RESOLVED, out.get(REQUESTER).type());

        Map<UUID, PlannedNotification> byOther = plan(status(LEAD_A, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, false, ASSIGNEE));
        assertEquals(NotificationType.TICKET_RESOLVED, byOther.get(REQUESTER).type());
        assertEquals(NotificationType.STATUS_CHANGED, byOther.get(ASSIGNEE).type());
    }

    @Test
    void reopeningTellsTheAssigneeOrTheLeadsAndTheRequesterIfSomeoneElseDidIt() {
        Map<UUID, PlannedNotification> byRequester = plan(status(REQUESTER, TicketStatus.RESOLVED, TicketStatus.REOPENED, false, ASSIGNEE));
        assertEquals(Set.of(ASSIGNEE), byRequester.keySet());
        assertEquals(NotificationType.TICKET_REOPENED, byRequester.get(ASSIGNEE).type());

        Map<UUID, PlannedNotification> unassigned = plan(status(REQUESTER, TicketStatus.RESOLVED, TicketStatus.REOPENED, false, null));
        assertEquals(Set.of(LEAD_A, LEAD_B), unassigned.keySet());

        Map<UUID, PlannedNotification> byAgent = plan(status(LEAD_A, TicketStatus.RESOLVED, TicketStatus.REOPENED, false, ASSIGNEE));
        assertEquals(NotificationType.TICKET_REOPENED, byAgent.get(ASSIGNEE).type());
        assertEquals(NotificationType.STATUS_CHANGED, byAgent.get(REQUESTER).type());
    }

    @Test
    void automaticChangesCausedByAPersonAreNotAnnouncedTwice() {
        assertEquals(0, plan(status(ASSIGNEE, TicketStatus.NEW, TicketStatus.TRIAGED, true, ASSIGNEE)).size());
        assertEquals(0, plan(status(REQUESTER, TicketStatus.WAITING_FOR_USER, TicketStatus.IN_PROGRESS, true, ASSIGNEE)).size());
    }

    @Test
    void theSystemClosingATicketOnlyTellsTheRequester() {
        Map<UUID, PlannedNotification> out = plan(status(null, TicketStatus.RESOLVED, TicketStatus.CLOSED, true, ASSIGNEE));
        assertEquals(Set.of(REQUESTER), out.keySet());
        assertEquals("Status changed from Resolved to Closed.", out.get(REQUESTER).body());
    }

    // ---- SLA ----------------------------------------------------------------------------------

    @Test
    void anSlaWarningGoesToTheAssigneeOrTheLeadsAndNeverToTheRequester() {
        Map<UUID, PlannedNotification> assigned = plan(sla(TicketSlaEvent.Kind.WARNING, TicketSlaEvent.Clock.RESOLUTION, ASSIGNEE));
        assertEquals(Set.of(ASSIGNEE), assigned.keySet());
        assertEquals(NotificationType.SLA_WARNING, assigned.get(ASSIGNEE).type());
        assertTrue(assigned.get(ASSIGNEE).body().startsWith("The resolution target is close to its deadline"));

        Map<UUID, PlannedNotification> unassigned = plan(sla(TicketSlaEvent.Kind.WARNING, TicketSlaEvent.Clock.FIRST_RESPONSE, null));
        assertEquals(Set.of(LEAD_A, LEAD_B), unassigned.keySet());
    }

    @Test
    void anSlaBreachGoesToTheAssigneeAndTheTeamLeads() {
        Map<UUID, PlannedNotification> out = plan(sla(TicketSlaEvent.Kind.BREACHED, TicketSlaEvent.Clock.FIRST_RESPONSE, ASSIGNEE));
        assertEquals(Set.of(ASSIGNEE, LEAD_A, LEAD_B), out.keySet());
        assertTrue(out.values().stream().allMatch(n -> n.type() == NotificationType.SLA_BREACHED));
        assertFalse(out.containsKey(REQUESTER));
    }

    // ---- wording ------------------------------------------------------------------------------

    @Test
    void titlesAndBodiesAreSingleLineAndBounded() {
        String nasty = "Line one\nLine two\r\n\t" + "x".repeat(900);
        TicketRef t = ticket(REQUESTER, ASSIGNEE, nasty);
        for (PlannedNotification n : NotificationPlanner.plan(new TicketCreatedEvent(t, REQUESTER, AT, TicketType.INCIDENT, Priority.CRITICAL), PEOPLE)) {
            assertTrue(n.title().length() <= 200, "title " + n.title().length());
            assertTrue(n.body().length() <= 500, "body " + n.body().length());
            assertFalse(n.title().contains("\n") || n.title().contains("\r") || n.title().contains("\t"));
            assertFalse(n.body().contains("\n") || n.body().contains("\r") || n.body().contains("\t"));
        }
        for (PlannedNotification n : NotificationPlanner.plan(
                new TicketAssignmentChangedEvent(t, LEAD_A, AT, null, TEAM), PEOPLE)) {
            assertTrue(n.title().length() <= 200 && n.body().length() <= 500);
            assertFalse(n.body().contains("\n"));
        }
    }

    @Test
    void textHelpersAreReadable() {
        assertEquals("a b c", NotificationText.line(" a \n b\t c ", 20));
        assertEquals("", NotificationText.line(null, 20));
        assertEquals("High", NotificationText.priority(Priority.HIGH));
        assertEquals("service request", NotificationText.type(TicketType.SERVICE_REQUEST));
        assertEquals("Waiting for you", NotificationText.status(TicketStatus.WAITING_FOR_USER));
        assertEquals("first response", NotificationText.clock(TicketSlaEvent.Clock.FIRST_RESPONSE));
    }

    // ---- dedupe -------------------------------------------------------------------------------

    @Test
    void theSameEventAlwaysProducesTheSameKeys() {
        TicketCommentAddedEvent event = comment(OTHER_AGENT, CommentVisibility.PUBLIC, false, ASSIGNEE);
        assertEquals(NotificationPlanner.plan(event, PEOPLE), NotificationPlanner.plan(event, PEOPLE));
    }

    @Test
    void differentCausesProduceDifferentKeys() {
        String first = plan(comment(OTHER_AGENT, CommentVisibility.PUBLIC, false, ASSIGNEE)).get(REQUESTER).dedupeKey();
        String second = plan(comment(OTHER_AGENT, CommentVisibility.PUBLIC, false, ASSIGNEE)).get(REQUESTER).dedupeKey();
        assertNotEquals(first, second, "another comment is another cause");

        String warnFirst = plan(sla(TicketSlaEvent.Kind.WARNING, TicketSlaEvent.Clock.FIRST_RESPONSE, ASSIGNEE)).get(ASSIGNEE).dedupeKey();
        String warnRes = plan(sla(TicketSlaEvent.Kind.WARNING, TicketSlaEvent.Clock.RESOLUTION, ASSIGNEE)).get(ASSIGNEE).dedupeKey();
        String breach = plan(sla(TicketSlaEvent.Kind.BREACHED, TicketSlaEvent.Clock.FIRST_RESPONSE, ASSIGNEE)).get(ASSIGNEE).dedupeKey();
        assertEquals(3, Set.of(warnFirst, warnRes, breach).size());

        String resolved = plan(status(LEAD_A, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, false, ASSIGNEE)).get(REQUESTER).dedupeKey();
        String reopened = plan(status(LEAD_A, TicketStatus.RESOLVED, TicketStatus.REOPENED, false, ASSIGNEE)).get(REQUESTER).dedupeKey();
        assertNotEquals(resolved, reopened);
    }

    @Test
    void keysFitTheColumnAndNameTheTicket() {
        for (PlannedNotification n : plan(comment(OTHER_AGENT, CommentVisibility.PUBLIC, false, ASSIGNEE)).values()) {
            assertTrue(n.dedupeKey().length() <= 160);
            assertTrue(n.dedupeKey().contains(TICKET.toString()));
            assertTrue(n.dedupeKey().startsWith(n.type().name()));
        }
    }

    // ---- other events and live updates --------------------------------------------------------

    @Test
    void eventsWithoutANotificationPlanNothing() {
        assertEquals(0, plan(new TicketPriorityChangedEvent(ticket(ASSIGNEE), LEAD_A, AT, TicketType.INCIDENT, Priority.LOW, Priority.HIGH)).size());
        assertEquals(0, plan(new TicketFieldsUpdatedEvent(ticket(ASSIGNEE), LEAD_A, AT, Set.of("title"))).size());
        assertEquals(0, plan(new TicketAttachmentChangedEvent(ticket(ASSIGNEE), LEAD_A, AT, true, false)).size());
    }

    private static Set<UUID> live(TicketDomainEvent event) {
        return NotificationPlanner.live(event, PEOPLE).map(LiveUpdate::recipients).orElse(Set.of());
    }

    @Test
    void liveUpdatesReachTheRequesterTheAssigneeAndTheTeam() {
        Set<UUID> recipients = live(status(LEAD_A, TicketStatus.TRIAGED, TicketStatus.IN_PROGRESS, false, ASSIGNEE));
        assertEquals(Set.of(REQUESTER, ASSIGNEE, OTHER_AGENT, LEAD_A, LEAD_B), recipients);
        assertEquals(LiveUpdate.Change.STATUS, NotificationPlanner.live(
                status(LEAD_A, TicketStatus.TRIAGED, TicketStatus.IN_PROGRESS, false, ASSIGNEE), PEOPLE).orElseThrow().change());
    }

    @Test
    void staffOnlyChangesDoNotReachTheRequester() {
        assertFalse(live(comment(ASSIGNEE, CommentVisibility.INTERNAL, false, ASSIGNEE)).contains(REQUESTER));
        assertTrue(live(comment(ASSIGNEE, CommentVisibility.PUBLIC, false, ASSIGNEE)).contains(REQUESTER));
        assertFalse(live(sla(TicketSlaEvent.Kind.BREACHED, TicketSlaEvent.Clock.RESOLUTION, ASSIGNEE)).contains(REQUESTER));
        assertFalse(live(new TicketAttachmentChangedEvent(ticket(ASSIGNEE), ASSIGNEE, AT, true, true)).contains(REQUESTER));
        assertTrue(live(new TicketAttachmentChangedEvent(ticket(ASSIGNEE), ASSIGNEE, AT, true, false)).contains(REQUESTER));
    }

    @Test
    void anAssignmentChangeAlsoRefreshesThePreviousAssignee() {
        Set<UUID> recipients = live(new TicketAssignmentChangedEvent(ticket(ASSIGNEE), LEAD_A, AT, PREVIOUS, TEAM));
        assertTrue(recipients.contains(PREVIOUS));
        assertTrue(recipients.contains(ASSIGNEE));
    }

    @Test
    void disabledUsersAndMissingPeopleAreNotLiveRecipients() {
        People people = new People(Set.of(REQUESTER), Set.of(DISABLED), Set.of());
        Set<UUID> only = NotificationPlanner.live(status(LEAD_A, TicketStatus.NEW, TicketStatus.TRIAGED, false, DISABLED), people)
                .orElseThrow().recipients();
        assertEquals(Set.of(REQUESTER), only);
        assertTrue(NotificationPlanner.live(status(LEAD_A, TicketStatus.NEW, TicketStatus.TRIAGED, false, null),
                new People(Set.of(), Set.of(), Set.of())).isEmpty());
    }

    @Test
    void aNewTicketRefreshesTheTeamsLists() {
        Set<UUID> recipients = live(new TicketCreatedEvent(ticket(null), REQUESTER, AT, TicketType.INCIDENT, Priority.LOW));
        assertTrue(recipients.containsAll(Set.of(OTHER_AGENT, LEAD_A, LEAD_B, REQUESTER)));
        assertEquals(List.of(LiveUpdate.Change.CREATED), List.of(NotificationPlanner.live(
                new TicketCreatedEvent(ticket(null), REQUESTER, AT, TicketType.INCIDENT, Priority.LOW), PEOPLE).orElseThrow().change()));
    }
}
