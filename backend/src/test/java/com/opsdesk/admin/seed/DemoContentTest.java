package com.opsdesk.admin.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.admin.seed.DemoContent.CategoryPlan;
import com.opsdesk.admin.seed.DemoContent.Person;
import com.opsdesk.admin.seed.DemoContent.TeamPlan;
import com.opsdesk.admin.seed.DemoContent.TicketPlan;
import com.opsdesk.common.limits.Limits;
import com.opsdesk.security.Role;
import com.opsdesk.tickets.domain.TicketStatus;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The demo data is plain content; these checks make sure every reference in it resolves and every plan is reachable. */
class DemoContentTest {

    private static final Map<String, Person> PEOPLE =
            DemoContent.PEOPLE.stream().collect(Collectors.toMap(Person::key, Function.identity()));
    private static final Map<String, CategoryPlan> CATEGORIES =
            DemoContent.CATEGORIES.stream().collect(Collectors.toMap(CategoryPlan::name, Function.identity()));
    private static final Map<String, TeamPlan> TEAMS =
            DemoContent.TEAMS.stream().collect(Collectors.toMap(TeamPlan::name, Function.identity()));

    @Test
    void everyRoleHasAnAccountAndAddressesAreOnTheReservedDomain() {
        Set<Role> roles = DemoContent.PEOPLE.stream().map(Person::role).collect(Collectors.toSet());
        assertEquals(Set.of(Role.values()), roles);
        for (Person person : DemoContent.PEOPLE) {
            assertTrue(person.email().endsWith("@demo.example"), person.email());
        }
        assertEquals(DemoContent.PEOPLE.size(), PEOPLE.size(), "keys are unique");
    }

    @Test
    void teamsReferenceExistingPeopleInTheRightRoles() {
        for (TeamPlan team : DemoContent.TEAMS) {
            for (String lead : team.leads()) {
                assertEquals(Role.TEAM_LEAD, PEOPLE.get(lead).role(), team.name() + " lead " + lead);
            }
            for (String member : team.members()) {
                assertEquals(Role.AGENT, PEOPLE.get(member).role(), team.name() + " member " + member);
            }
        }
        for (CategoryPlan category : DemoContent.CATEGORIES) {
            assertTrue(TEAMS.containsKey(category.team()), category.name());
        }
    }

    @Test
    void articlesAreWrittenByAgentsAndPublishedByLeadsOfExistingCategories() {
        Set<String> titles = new HashSet<>();
        for (var article : DemoContent.ARTICLES) {
            assertTrue(titles.add(article.title()), "unique title " + article.title());
            assertEquals(Role.AGENT, PEOPLE.get(article.author()).role(), article.title());
            assertEquals(Role.TEAM_LEAD, PEOPLE.get(article.publisher()).role(), article.title());
            assertTrue(CATEGORIES.containsKey(article.category()), article.title());
            assertTrue(article.summary().length() >= 20, article.title());
            assertTrue(article.content().strip().length() >= 100, article.title());
            assertFalse(article.tags().isEmpty(), article.title());
        }
    }

    @Test
    void everyTicketPlanIsValidAndReachable() {
        Set<String> titles = new HashSet<>();
        for (TicketPlan plan : DemoContent.TICKETS) {
            String label = plan.title();
            assertTrue(titles.add(label), "unique title " + label);
            assertTrue(label.length() >= Limits.TITLE_MIN && label.length() <= Limits.TITLE_MAX, label);
            assertTrue(plan.description().length() >= Limits.DESCRIPTION_MIN
                    && plan.description().length() <= Limits.DESCRIPTION_MAX, label);
            assertEquals(Role.EMPLOYEE, PEOPLE.get(plan.requester()).role(), label);

            CategoryPlan category = CATEGORIES.get(plan.category());
            assertNotNull(category, label);
            assertTrue(category.type() == null || category.type() == plan.type(), label + ": category fits the ticket type");

            if (plan.assignee() == null) {
                assertEquals(TicketStatus.NEW, plan.target(), label + ": unassigned tickets stay NEW");
                assertTrue(plan.comments().isEmpty(), label);
                continue;
            }
            TeamPlan team = TEAMS.get(category.team());
            assertTrue(team.members().contains(plan.assignee()), label + ": the assignee belongs to the category's team");
            if (plan.assignedBy() != null) {
                assertTrue(team.leads().contains(plan.assignedBy()), label + ": only a lead of the team assigns");
            }
            for (var comment : plan.comments()) {
                assertTrue(PEOPLE.containsKey(comment.author()), label);
            }
            assertReachable(plan);
        }
    }

    private static void assertReachable(TicketPlan plan) {
        TicketStatus current = TicketStatus.TRIAGED;
        int steps = 0;
        boolean resolved = false;
        while (current != plan.target()) {
            TicketStatus next = DemoContent.nextStep(current, plan.target());
            assertNotNull(next, plan.title() + ": cannot get from " + current + " to " + plan.target());
            resolved |= next == TicketStatus.RESOLVED;
            current = next;
            assertTrue(++steps < 6, plan.title() + ": loops");
        }
        switch (plan.target()) {
            case WAITING_FOR_USER -> {
                assertNotNull(plan.note(), plan.title() + ": a question for the requester is required");
                assertNull(plan.resolution(), plan.title());
            }
            case RESOLVED, CLOSED -> assertNotNull(plan.resolution(), plan.title() + ": a resolution summary is required");
            case REOPENED -> {
                assertNotNull(plan.resolution(), plan.title());
                assertNotNull(plan.note(), plan.title() + ": a reason for reopening is required");
                assertTrue(resolved, plan.title());
            }
            default -> { }
        }
        if (plan.resolution() != null) {
            assertTrue(plan.resolution().length() <= Limits.RESOLUTION_SUMMARY_MAX, plan.title());
        }
    }

    @Test
    void theWorkflowStepsFollowTheDocumentedPath() {
        assertEquals(TicketStatus.IN_PROGRESS, DemoContent.nextStep(TicketStatus.TRIAGED, TicketStatus.RESOLVED));
        assertEquals(TicketStatus.RESOLVED, DemoContent.nextStep(TicketStatus.IN_PROGRESS, TicketStatus.CLOSED));
        assertEquals(TicketStatus.CLOSED, DemoContent.nextStep(TicketStatus.RESOLVED, TicketStatus.CLOSED));
        assertEquals(TicketStatus.REOPENED, DemoContent.nextStep(TicketStatus.RESOLVED, TicketStatus.REOPENED));
        assertEquals(TicketStatus.WAITING_FOR_USER, DemoContent.nextStep(TicketStatus.TRIAGED, TicketStatus.WAITING_FOR_USER));
        assertNull(DemoContent.nextStep(TicketStatus.CLOSED, TicketStatus.IN_PROGRESS));
    }

    @Test
    void sufficientlyManyDocksToShowAKnowledgeBaseGap() {
        long docking = DemoContent.TICKETS.stream().filter(t -> t.title().startsWith("Docking station")).count();
        assertTrue(docking >= 3, "three tickets without an article produce a visible gap in the insights");
        List<String> articleText = DemoContent.ARTICLES.stream().map(a -> (a.title() + a.content()).toLowerCase()).toList();
        assertTrue(articleText.stream().noneMatch(text -> text.contains("docking")));
    }
}
