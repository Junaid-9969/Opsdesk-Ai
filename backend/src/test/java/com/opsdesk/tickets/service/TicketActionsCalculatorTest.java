package com.opsdesk.tickets.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.security.AppUser;
import com.opsdesk.security.Role;
import com.opsdesk.testsupport.Users;
import com.opsdesk.tickets.domain.Level;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.Ticket;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import com.opsdesk.tickets.dto.TicketActions;
import com.opsdesk.tickets.dto.TransitionOption;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class TicketActionsCalculatorTest {

    private static final Instant NOW = Instant.parse("2026-03-01T09:00:00Z");

    private final UUID teamId = UUID.randomUUID();
    private final UUID requesterId = UUID.randomUUID();
    private final AppUser requester = Users.withId(requesterId, "Eve", Role.EMPLOYEE);
    private final AppUser agent = Users.inTeam("Ann", teamId, false, Role.AGENT);
    private final AppUser lead = Users.inTeam("Lena", teamId, true, Role.TEAM_LEAD);
    private final AppUser otherTeamAgent = Users.inTeam("Omar", UUID.randomUUID(), false, Role.AGENT);
    private final AppUser admin = Users.of("Root", Role.ADMIN);
    private final AppUser auditor = Users.of("Audrey", Role.AUDITOR);

    private Ticket ticket(TicketStatus status, UUID assigneeId) {
        Ticket ticket = Ticket.create(UUID.randomUUID(), "OPS-000001", "Printer jams", "The printer on floor 3 jams",
                TicketType.INCIDENT, Priority.MEDIUM, Level.MEDIUM, Level.MEDIUM, UUID.randomUUID(), teamId,
                requesterId, List.of(), NOW);
        if (assigneeId != null) {
            ticket.assignTo(assigneeId, NOW);
        }
        if (status != TicketStatus.NEW) {
            ticket.applyStatus(status, NOW);
        }
        return ticket;
    }

    @Test
    void theRequesterMayOnlyCommentPubliclyAndAttach() {
        TicketActions actions = TicketActionsCalculator.actions(requester, ticket(TicketStatus.NEW, null));
        assertTrue(actions.canCommentPublic());
        assertTrue(actions.canAttach());
        assertFalse(actions.canEdit());
        assertFalse(actions.canAssign());
        assertFalse(actions.canAcceptForSelf());
        assertFalse(actions.canCommentInternal());
        assertFalse(actions.canLinkTickets());
        assertFalse(actions.canUseAi());
    }

    @Test
    void aTeamAgentCanWorkOnAnUnassignedTicketOfTheQueue() {
        TicketActions actions = TicketActionsCalculator.actions(agent, ticket(TicketStatus.NEW, null));
        assertTrue(actions.canEdit());
        assertTrue(actions.canAcceptForSelf());
        assertTrue(actions.canCommentPublic());
        assertTrue(actions.canCommentInternal());
        assertTrue(actions.canLinkTickets());
        assertTrue(actions.canUseAi());
        assertFalse(actions.canAssign());
    }

    @Test
    void anAssignedTicketCannotBeAcceptedAgain() {
        assertFalse(TicketActionsCalculator.actions(agent, ticket(TicketStatus.TRIAGED, agent.getId()))
                .canAcceptForSelf());
        assertFalse(TicketActionsCalculator.actions(lead, ticket(TicketStatus.TRIAGED, agent.getId()))
                .canAcceptForSelf());
    }

    @Test
    void aResolvedTicketCannotBeAccepted() {
        assertFalse(TicketActionsCalculator.actions(agent, ticket(TicketStatus.RESOLVED, null)).canAcceptForSelf());
    }

    @Test
    void onlyTheLeadOfTheTeamAndAdministratorsCanAssign() {
        Ticket ticket = ticket(TicketStatus.TRIAGED, agent.getId());
        assertTrue(TicketActionsCalculator.actions(lead, ticket).canAssign());
        assertTrue(TicketActionsCalculator.actions(admin, ticket).canAssign());
        assertFalse(TicketActionsCalculator.actions(agent, ticket).canAssign());
        assertFalse(TicketActionsCalculator.actions(otherTeamAgent, ticket).canAssign());
    }

    @Test
    void anAgentOfAnotherTeamHasNoStaffActions() {
        TicketActions actions = TicketActionsCalculator.actions(otherTeamAgent, ticket(TicketStatus.NEW, null));
        assertFalse(actions.canEdit());
        assertFalse(actions.canAcceptForSelf());
        assertFalse(actions.canCommentInternal());
        assertFalse(actions.canUseAi());
    }

    @Test
    void anAgentWhoIsAlsoTheRequesterCannotReadInternalNotesOnTheirOwnTicket() {
        Ticket ownTicket = Ticket.create(UUID.randomUUID(), "OPS-000002", "Own request", "A request of an agent",
                TicketType.SERVICE_REQUEST, Priority.LOW, Level.LOW, Level.LOW, UUID.randomUUID(), teamId,
                agent.getId(), List.of(), NOW);
        assertFalse(TicketActionsCalculator.actions(agent, ownTicket).canCommentInternal());
        assertTrue(TicketActionsCalculator.actions(agent, ownTicket).canCommentPublic());
    }

    @Test
    void aClosedTicketOffersNothingToChange() {
        Ticket closed = ticket(TicketStatus.CLOSED, agent.getId());
        for (AppUser user : List.of(requester, agent, lead, admin)) {
            TicketActions actions = TicketActionsCalculator.actions(user, closed);
            assertFalse(actions.canEdit(), user.getDisplayName());
            assertFalse(actions.canAssign(), user.getDisplayName());
            assertFalse(actions.canAcceptForSelf(), user.getDisplayName());
            assertFalse(actions.canCommentPublic(), user.getDisplayName());
            assertFalse(actions.canCommentInternal(), user.getDisplayName());
            assertFalse(actions.canAttach(), user.getDisplayName());
            assertFalse(actions.canLinkTickets(), user.getDisplayName());
        }
        assertTrue(TicketActionsCalculator.transitions(admin, closed, true).isEmpty());
    }

    @Test
    void anAuditorCanDoNothingWithTickets() {
        TicketActions actions = TicketActionsCalculator.actions(auditor, ticket(TicketStatus.NEW, null));
        assertFalse(actions.canEdit());
        assertFalse(actions.canAcceptForSelf());
        assertFalse(actions.canCommentPublic());
        assertFalse(actions.canCommentInternal());
        assertFalse(actions.canAttach());
        assertTrue(TicketActionsCalculator.transitions(auditor, ticket(TicketStatus.NEW, null), true).isEmpty());
    }

    @Test
    void anAdministratorCanEditAnyOpenTicket() {
        TicketActions actions = TicketActionsCalculator.actions(admin, ticket(TicketStatus.IN_PROGRESS, agent.getId()));
        assertTrue(actions.canEdit());
        assertTrue(actions.canLinkTickets());
        assertTrue(actions.canCommentInternal());
    }

    // ---- transitions ----

    private static Set<TicketStatus> targets(List<TransitionOption> options) {
        return options.stream().map(TransitionOption::to).collect(Collectors.toSet());
    }

    @Test
    void theRequesterCanConfirmOrReopenAResolvedTicketWithinTheWindow() {
        List<TransitionOption> options =
                TicketActionsCalculator.transitions(requester, ticket(TicketStatus.RESOLVED, agent.getId()), true);
        assertEquals(Set.of(TicketStatus.CLOSED, TicketStatus.REOPENED), targets(options));
        TransitionOption reopen = options.stream().filter(o -> o.to() == TicketStatus.REOPENED).findFirst().orElseThrow();
        assertTrue(reopen.requiresComment());
    }

    @Test
    void afterTheWindowTheRequesterCanOnlyConfirm() {
        assertEquals(Set.of(TicketStatus.CLOSED),
                targets(TicketActionsCalculator.transitions(requester, ticket(TicketStatus.RESOLVED, agent.getId()), false)));
    }

    @Test
    void theRequesterCannotDriveTheTicketWhileItIsBeingWorkedOn() {
        assertTrue(TicketActionsCalculator.transitions(requester, ticket(TicketStatus.IN_PROGRESS, agent.getId()), true)
                .isEmpty());
        assertTrue(TicketActionsCalculator.transitions(requester, ticket(TicketStatus.NEW, null), true).isEmpty());
    }

    @Test
    void anAgentOfTheTeamCanResolveOrAskForInformationWhileWorking() {
        Set<TicketStatus> targets = targets(
                TicketActionsCalculator.transitions(agent, ticket(TicketStatus.IN_PROGRESS, agent.getId()), true));
        assertEquals(Set.of(TicketStatus.WAITING_FOR_USER, TicketStatus.RESOLVED), targets);
    }

    @Test
    void resolvingNeedsASummaryAndAskingNeedsAMessage() {
        List<TransitionOption> options =
                TicketActionsCalculator.transitions(agent, ticket(TicketStatus.IN_PROGRESS, agent.getId()), true);
        for (TransitionOption option : options) {
            if (option.to() == TicketStatus.RESOLVED) {
                assertTrue(option.requiresResolutionSummary());
            }
            if (option.to() == TicketStatus.WAITING_FOR_USER) {
                assertTrue(option.requiresComment());
            }
        }
    }

    @Test
    void anAgentOfAnotherTeamHasNoTransitions() {
        assertTrue(TicketActionsCalculator.transitions(otherTeamAgent,
                ticket(TicketStatus.IN_PROGRESS, agent.getId()), true).isEmpty());
    }
}
