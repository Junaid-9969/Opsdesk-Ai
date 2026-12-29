package com.opsdesk.tickets.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Role;
import com.opsdesk.sla.api.SlaState;
import com.opsdesk.testsupport.Users;
import com.opsdesk.tickets.domain.Priority;
import com.opsdesk.tickets.domain.TicketStatus;
import com.opsdesk.tickets.domain.TicketType;
import com.opsdesk.tickets.dto.TicketSearchParams;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TicketListQueryTest {

    private static final Instant NOW = Instant.parse("2026-03-10T12:00:00Z");

    private final UUID teamId = UUID.randomUUID();
    private final AppUser employee = Users.of("Eve", Role.EMPLOYEE);
    private final AppUser agent = Users.inTeam("Ann", teamId, false, Role.AGENT);
    private final AppUser admin = Users.of("Root", Role.ADMIN);

    /** Mutable stand-in for the immutable record, so that a test sets only what it needs. */
    private static final class P {
        String q;
        List<TicketStatus> status;
        List<Priority> priority;
        TicketType type;
        UUID categoryId;
        UUID teamId;
        UUID assigneeId;
        TicketSearchParams.Scope scope;
        TicketSearchParams.Assignment assignment;
        List<SlaState> sla;
        Boolean overdue;
        Boolean open;
        LocalDate from;
        LocalDate to;
        Integer page;
        Integer size;
        String sort;

        TicketSearchParams build() {
            return new TicketSearchParams(q, status, priority, type, categoryId, teamId, assigneeId, scope, assignment,
                    sla, overdue, open, from, to, page, size, sort);
        }
    }

    private static TicketListQuery.Built build(AppUser viewer, P p) {
        return TicketListQuery.build(viewer, p.build(), NOW);
    }

    private static void assertRejected(ErrorCode code, Runnable action) {
        ApiException error = assertThrows(ApiException.class, action::run);
        assertEquals(code, error.code());
    }

    @Test
    void theDefaultIsNewestFirstWithStablePaging() {
        TicketListQuery.Built built = build(employee, new P());
        assertTrue(built.selectSql().startsWith("SELECT t.id FROM tickets t WHERE (t.requester_id = :viewerId)"));
        assertTrue(built.selectSql().contains("ORDER BY t.created_at DESC NULLS LAST, t.id DESC"));
        assertTrue(built.selectSql().endsWith("LIMIT :limit OFFSET :offset"));
        assertEquals(20, built.params().get("limit"));
        assertEquals(0L, built.params().get("offset"));
        assertTrue(built.countSql().startsWith("SELECT COUNT(*) FROM tickets t WHERE"));
        assertFalse(built.countSql().contains("ORDER BY"));
        assertFalse(built.countSql().contains("LIMIT"));
        assertFalse(built.selectSql().contains("ticket_sla"));
    }

    @Test
    void pagingIsBounded() {
        P p = new P();
        p.page = 2;
        p.size = 10;
        assertEquals(20L, build(employee, p).params().get("offset"));
        p.size = 101;
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> build(employee, p));
        p.size = 10;
        p.page = -1;
        assertRejected(ErrorCode.VALIDATION_FAILED, () -> build(employee, p));
    }

    @Test
    void anAdministratorSeesEverythingSoVisibilityIsTrue() {
        assertTrue(build(admin, new P()).selectSql().contains("WHERE TRUE"));
    }

    @Test
    void anAuditorSeesNoTickets() {
        assertTrue(build(Users.of("Audrey", Role.AUDITOR), new P()).selectSql().contains("WHERE FALSE"));
    }

    @Test
    void filtersAreBoundParametersNotSqlText() {
        P p = new P();
        UUID category = UUID.randomUUID();
        UUID team = UUID.randomUUID();
        UUID assignee = UUID.randomUUID();
        p.status = List.of(TicketStatus.NEW, TicketStatus.TRIAGED);
        p.priority = List.of(Priority.HIGH);
        p.type = TicketType.INCIDENT;
        p.categoryId = category;
        p.teamId = team;
        p.assigneeId = assignee;
        TicketListQuery.Built built = build(admin, p);
        assertTrue(built.selectSql().contains("t.status IN (:status)"));
        assertTrue(built.selectSql().contains("t.priority IN (:priority)"));
        assertTrue(built.selectSql().contains("t.ticket_type = :ticketType"));
        assertEquals(List.of("NEW", "TRIAGED"), built.params().get("status"));
        assertEquals(List.of("HIGH"), built.params().get("priority"));
        assertEquals("INCIDENT", built.params().get("ticketType"));
        assertEquals(category, built.params().get("categoryId"));
        assertEquals(team, built.params().get("teamId"));
        assertEquals(assignee, built.params().get("assigneeId"));
        assertFalse(built.selectSql().contains("'TRIAGED'"));
        assertFalse(built.selectSql().contains(category.toString()));
    }

    @Test
    void theScopeOnlyNarrowsFurther() {
        P p = new P();
        p.scope = TicketSearchParams.Scope.MY_REQUESTS;
        assertTrue(build(agent, p).selectSql().contains("t.requester_id = :viewerId"));
        p.scope = TicketSearchParams.Scope.ASSIGNED_TO_ME;
        assertTrue(build(agent, p).selectSql().contains("t.assignee_id = :viewerId"));
        p.scope = TicketSearchParams.Scope.MY_TEAMS;
        TicketListQuery.Built teams = build(agent, p);
        assertTrue(teams.selectSql().contains("t.team_id IN (:viewerTeamIds)"));
        assertEquals(List.of(teamId), teams.params().get("viewerTeamIds"));
        assertTrue(build(admin, p).selectSql().contains("AND FALSE"));
        p.scope = TicketSearchParams.Scope.ALL;
        assertFalse(build(employee, p).selectSql().contains("AND FALSE"));
    }

    @Test
    void assignmentFilter() {
        P p = new P();
        p.assignment = TicketSearchParams.Assignment.UNASSIGNED;
        assertTrue(build(agent, p).selectSql().contains("t.assignee_id IS NULL"));
        p.assignment = TicketSearchParams.Assignment.ASSIGNED;
        assertTrue(build(agent, p).selectSql().contains("t.assignee_id IS NOT NULL"));
    }

    @Test
    void openAndClosedFilters() {
        P p = new P();
        p.open = true;
        assertTrue(build(agent, p).selectSql().contains("t.status NOT IN ('RESOLVED', 'CLOSED')"));
        p.open = false;
        assertTrue(build(agent, p).selectSql().contains("t.status IN ('RESOLVED', 'CLOSED')"));
    }

    // ---- text search ----

    @Test
    void aTicketNumberIsFoundWhetherOrNotItIsPaddedOrPrefixed() {
        P p = new P();
        p.q = "ops-12";
        TicketListQuery.Built built = build(agent, p);
        assertEquals("OPS-000012", built.params().get("numExact"));
        assertEquals("OPS-12%", built.params().get("numPrefix"));
        assertFalse(built.params().containsKey("tsq"));
        assertTrue(built.selectSql().contains("t.ticket_number = :numExact"));

        p.q = "OPS-000123";
        TicketListQuery.Built full = build(agent, p);
        assertEquals("OPS-000123", full.params().get("numExact"));
        assertFalse(full.params().containsKey("numPrefix"));

        p.q = "ops12";
        assertEquals("OPS-000012", build(agent, p).params().get("numExact"));
    }

    @Test
    void digitsAloneMatchTheNumberOrTheText() {
        P p = new P();
        p.q = "42";
        TicketListQuery.Built built = build(agent, p);
        assertEquals("OPS-000042", built.params().get("numExact"));
        assertTrue(built.params().containsKey("tsq"));
        assertTrue(built.selectSql().contains(" OR t.search_vector @@ to_tsquery('english', :tsq)"));
        assertTrue(built.selectSql().contains("CASE WHEN t.ticket_number = :numExact THEN 1 ELSE 0 END DESC"));
    }

    @Test
    void wordsUseFullTextSearchRankedByRelevanceUnlessASortIsChosen() {
        P p = new P();
        p.q = "printer jam";
        TicketListQuery.Built ranked = build(employee, p);
        assertTrue(ranked.params().get("tsq") instanceof String text && !text.isBlank());
        assertTrue(ranked.selectSql().contains("t.search_vector @@ to_tsquery('english', :tsq)"));
        assertTrue(ranked.selectSql().contains("ORDER BY ts_rank_cd(t.search_vector, to_tsquery('english', :tsq)) DESC"));
        assertTrue(ranked.countSql().contains("to_tsquery('english', :tsq)"));
        assertFalse(ranked.countSql().contains("ts_rank_cd"));

        p.sort = "createdAt,asc";
        TicketListQuery.Built sorted = build(employee, p);
        assertFalse(sorted.selectSql().contains("ts_rank_cd"));
        assertTrue(sorted.selectSql().contains("ORDER BY t.created_at ASC NULLS LAST, t.id ASC"));
    }

    @Test
    void aSearchOfOnlyPunctuationFindsNothingInsteadOfEverything() {
        P p = new P();
        p.q = "!!! ???";
        assertTrue(build(agent, p).selectSql().contains("AND FALSE"));
    }

    @Test
    void searchTextNeverReachesTheSql() {
        P p = new P();
        p.q = "'; DROP TABLE tickets; --";
        TicketListQuery.Built built = build(agent, p);
        assertFalse(built.selectSql().contains("DROP"));
        assertFalse(built.countSql().contains("DROP"));
        assertFalse(built.params().get("tsq").toString().contains(";"));
    }

    @Test
    void aBlankSearchIsIgnored() {
        P p = new P();
        p.q = "   ";
        TicketListQuery.Built built = build(employee, p);
        assertFalse(built.params().containsKey("tsq"));
        assertFalse(built.selectSql().contains("search_vector"));
    }

    // ---- SLA ----

    @Test
    void slaFiltersAndSortingNeedTheSlaPermission() {
        P p = new P();
        p.sla = List.of(SlaState.BREACHED);
        assertRejected(ErrorCode.ACCESS_DENIED, () -> build(employee, p));
        P overdue = new P();
        overdue.overdue = true;
        assertRejected(ErrorCode.ACCESS_DENIED, () -> build(employee, overdue));
        P sorted = new P();
        sorted.sort = "resolutionDueAt,asc";
        assertRejected(ErrorCode.ACCESS_DENIED, () -> build(employee, sorted));
    }

    @Test
    void anSlaStateFilterJoinsTheSlaTable() {
        P p = new P();
        p.sla = List.of(SlaState.BREACHED, SlaState.AT_RISK);
        TicketListQuery.Built built = build(agent, p);
        assertTrue(built.selectSql().contains("LEFT JOIN ticket_sla s ON s.ticket_id = t.id"));
        assertTrue(built.countSql().contains("LEFT JOIN ticket_sla s ON s.ticket_id = t.id"));
        assertTrue(built.selectSql().contains(") IN (:slaState)"));
        assertEquals(List.of("BREACHED", "AT_RISK"), built.params().get("slaState"));
    }

    @Test
    void overdueComparesTheDeadlineWithTheClockAndCanBeNegated() {
        P p = new P();
        p.overdue = true;
        TicketListQuery.Built overdue = build(agent, p);
        assertTrue(overdue.selectSql().contains("s.res_due_at < :now"));
        assertEquals(NOW, ((OffsetDateTime) overdue.params().get("now")).toInstant());
        p.overdue = false;
        assertTrue(build(agent, p).selectSql().contains("NOT ("));
    }

    // ---- dates and sorting ----

    @Test
    void theLastDayOfADateRangeIsIncluded() {
        P p = new P();
        p.from = LocalDate.parse("2026-03-01");
        p.to = LocalDate.parse("2026-03-05");
        TicketListQuery.Built built = build(agent, p);
        assertEquals(Instant.parse("2026-03-01T00:00:00Z"), ((OffsetDateTime) built.params().get("createdFrom")).toInstant());
        assertEquals(Instant.parse("2026-03-06T00:00:00Z"),
                ((OffsetDateTime) built.params().get("createdToExclusive")).toInstant());
        assertTrue(built.selectSql().contains("t.created_at >= :createdFrom"));
        assertTrue(built.selectSql().contains("t.created_at < :createdToExclusive"));
    }

    @Test
    void aReversedDateRangeIsRejected() {
        P p = new P();
        p.from = LocalDate.parse("2026-03-05");
        p.to = LocalDate.parse("2026-03-01");
        ApiException error = assertThrows(ApiException.class, () -> build(agent, p));
        assertEquals("createdTo", error.fieldErrors().get(0).field());
    }

    @Test
    void sortingGoesThroughAWhitelist() {
        P p = new P();
        p.sort = "priority,desc";
        assertTrue(build(agent, p).selectSql().contains("ORDER BY (3 - (CASE t.priority"));
        p.sort = "status,asc";
        assertTrue(build(agent, p).selectSql().contains("ORDER BY (CASE t.status"));
        p.sort = "ticketNumber,asc";
        assertTrue(build(agent, p).selectSql().contains("ORDER BY t.ticket_number ASC"));
        p.sort = "ticketNumber"; // no direction: the endpoint default (newest/highest first) applies
        assertTrue(build(agent, p).selectSql().contains("ORDER BY t.ticket_number DESC"));
        p.sort = "resolutionDueAt,asc";
        TicketListQuery.Built bySla = build(agent, p);
        assertTrue(bySla.selectSql().contains("LEFT JOIN ticket_sla s"));
        assertTrue(bySla.selectSql().contains("ORDER BY s.res_due_at ASC NULLS LAST"));
        for (String bad : List.of("password,asc", "createdAt;DROP TABLE tickets,asc", "t.id,asc", "createdAt,sideways")) {
            p.sort = bad;
            assertRejected(ErrorCode.VALIDATION_FAILED, () -> build(agent, p));
        }
    }
}
