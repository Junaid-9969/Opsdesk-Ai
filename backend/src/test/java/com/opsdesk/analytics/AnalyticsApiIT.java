package com.opsdesk.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import com.opsdesk.testsupport.TestData;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * The dashboards and the CSV report through the real security chain and a real PostgreSQL: each role gets its own
 * dashboard and nobody gets another's, with figures that follow the tickets created through the API. The arithmetic
 * itself (definitions, boundaries, large data sets) is covered by the unit tests and docs/metrics.md. Needs Docker; runs
 * with {@code ./mvnw verify}.
 */
class AnalyticsApiIT extends AbstractIntegrationTest {

    private static final String TICKETS = "/api/v1/tickets";
    private static final String ANALYTICS = "/api/v1/analytics";
    private static final String REPORT = "/api/v1/reports/tickets.csv";

    private UUID annId;
    private ApiClient eve;
    private ApiClient eli;
    private ApiClient ann;
    private ApiClient lea;
    private ApiClient root;
    private ApiClient audrey;

    @BeforeEach
    void people() throws Exception {
        data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        data.user("eli@example.com", "Eli Employee", Role.EMPLOYEE);
        annId = data.user("ann@example.com", "Ann Agent", Role.AGENT);
        UUID leaId = data.user("lea@example.com", "Lea Lead", Role.TEAM_LEAD);
        data.user("root@example.com", "Rita Root", Role.ADMIN);
        data.user("audrey@example.com", "Audrey Auditor", Role.AUDITOR);
        data.member(TestData.DEFAULT_TEAM_ID, annId, TeamRole.MEMBER);
        data.member(TestData.DEFAULT_TEAM_ID, leaId, TeamRole.LEAD);
        eve = loginAs("eve@example.com");
        eli = loginAs("eli@example.com");
        ann = loginAs("ann@example.com");
        lea = loginAs("lea@example.com");
        root = loginAs("root@example.com");
        audrey = loginAs("audrey@example.com");
    }

    private JsonNode expect(ResultActions actions, int expectedStatus) throws Exception {
        actions.andExpect(status().is(expectedStatus));
        String content = actions.andReturn().getResponse().getContentAsString();
        return content == null || content.isEmpty() ? null : json.readTree(content);
    }

    private String createTicket(ApiClient as, String title) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "The description of '" + title + "' with enough detail to be useful.");
        body.put("ticketType", "INCIDENT");
        body.put("categoryId", TestData.DEFAULT_CATEGORY_ID.toString());
        body.put("impact", "MEDIUM");
        body.put("urgency", "MEDIUM");
        return expect(as.postJson(TICKETS, body), 201).path("id").asString();
    }

    private void resolve(String id) throws Exception {
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        expect(ann.postJson(TICKETS + "/{id}/transitions", Map.of("to", "IN_PROGRESS"), id), 200);
        Map<String, Object> resolve = new LinkedHashMap<>();
        resolve.put("to", "RESOLVED");
        resolve.put("resolutionSummary", "Restarted the service and confirmed that the problem is gone.");
        expect(ann.postJson(TICKETS + "/{id}/transitions", resolve, id), 200);
    }

    @Test
    void everyDashboardNeedsASessionAndEachRoleSeesOnlyItsOwn() throws Exception {
        for (String path : List.of("/employee", "/agent", "/team", "/admin", "/auditor")) {
            assertEquals(401, anonymous().get(ANALYTICS + path).andReturn().getResponse().getStatus(), path);
        }
        assertEquals(401, anonymous().get(REPORT).andReturn().getResponse().getStatus());

        for (String path : List.of("/agent", "/team", "/admin", "/auditor")) {
            assertEquals("ACCESS_DENIED", expect(eve.get(ANALYTICS + path), 403).path("code").asString(), "employee " + path);
        }
        for (String path : List.of("/team", "/admin", "/auditor")) {
            assertEquals("ACCESS_DENIED", expect(ann.get(ANALYTICS + path), 403).path("code").asString(), "agent " + path);
        }
        for (String path : List.of("/admin", "/auditor")) {
            assertEquals("ACCESS_DENIED", expect(lea.get(ANALYTICS + path), 403).path("code").asString(), "lead " + path);
        }
        for (String path : List.of("/employee", "/agent", "/team", "/admin")) {
            assertEquals("ACCESS_DENIED", expect(audrey.get(ANALYTICS + path), 403).path("code").asString(), "auditor " + path);
        }
        assertEquals("ACCESS_DENIED", expect(audrey.get(REPORT), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(eve.get(REPORT), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(ann.get(REPORT), 403).path("code").asString());
    }

    @Test
    void theEmployeeDashboardCountsOnlyTheEmployeesOwnTickets() throws Exception {
        createTicket(eve, "Cannot print the quarterly report");
        createTicket(eve, "VPN drops every hour");
        createTicket(eli, "Laptop battery drains fast");

        JsonNode mine = expect(eve.get(ANALYTICS + "/employee"), 200);
        assertEquals(2, mine.path("openTickets").asInt());
        assertEquals(0, mine.path("waitingForResponse").asInt());
        assertEquals(0, mine.path("resolvedLast30Days").asInt());
        assertEquals(2, mine.path("recentTickets").size());
        for (JsonNode ticket : mine.path("recentTickets")) {
            assertEquals("Eve Employee", ticket.path("requester").path("displayName").asString());
        }
        assertEquals(1, expect(eli.get(ANALYTICS + "/employee"), 200).path("openTickets").asInt());
    }

    @Test
    void theAgentDashboardFollowsTheQueueAndMyAssignments() throws Exception {
        String first = createTicket(eve, "Cannot print the quarterly report");
        createTicket(eve, "VPN drops every hour");
        createTicket(eli, "Laptop battery drains fast");

        JsonNode before = expect(ann.get(ANALYTICS + "/agent"), 200);
        assertEquals(0, before.path("assignedOpen").asInt());
        assertEquals(3, before.path("unassignedInMyQueues").asInt());
        assertEquals(3, before.path("attentionQueue").size());

        expect(ann.post(TICKETS + "/{id}/accept", first), 200);
        JsonNode after = expect(ann.get(ANALYTICS + "/agent"), 200);
        assertEquals(1, after.path("assignedOpen").asInt());
        assertEquals(2, after.path("unassignedInMyQueues").asInt());
    }

    @Test
    void aResolvedTicketMovesFromOpenToResolvedAndShowsInTheTrend() throws Exception {
        String id = createTicket(eve, "Cannot print the quarterly report");
        createTicket(eve, "VPN drops every hour");
        resolve(id);

        JsonNode dashboard = expect(eve.get(ANALYTICS + "/employee"), 200);
        assertEquals(1, dashboard.path("openTickets").asInt());
        assertEquals(1, dashboard.path("resolvedLast30Days").asInt());

        JsonNode org = expect(root.get(ANALYTICS + "/admin"), 200);
        assertEquals(30, org.path("periodDays").asInt());
        assertEquals(2, org.path("totalTickets").asInt());
        assertEquals(1, org.path("openTickets").asInt());
        assertEquals(2, org.path("createdInPeriod").asInt());
        assertEquals(1, org.path("resolvedInPeriod").asInt());
        assertEquals(30, org.path("openVsResolved").size());
        long opened = 0;
        long resolved = 0;
        for (JsonNode point : org.path("openVsResolved")) {
            opened += point.path("opened").asLong();
            resolved += point.path("resolved").asLong();
        }
        assertEquals(2, opened);
        assertEquals(1, resolved);
        assertTrue(org.has("health"));
        assertEquals(7, org.path("statusDistribution").size());
    }

    @Test
    void theTeamLeadSeesTheirTeamAndTheAdministratorTheWholeOrganisation() throws Exception {
        createTicket(eve, "Cannot print the quarterly report");
        createTicket(eli, "Laptop battery drains fast");

        JsonNode team = expect(lea.get(ANALYTICS + "/team"), 200);
        assertEquals(TestData.DEFAULT_TEAM_ID.toString(), team.path("team").path("id").asString());
        assertEquals(2, team.path("backlog").asInt());
        assertEquals(1, team.path("availableTeams").size());

        UUID otherTeam = data.team("Network");
        assertEquals("ACCESS_DENIED", expect(lea.get(ANALYTICS + "/team?teamId=" + otherTeam), 403).path("code").asString());
        assertEquals("NOT_FOUND", expect(lea.get(ANALYTICS + "/team?teamId=" + UUID.randomUUID()), 404).path("code").asString());

        JsonNode org = expect(root.get(ANALYTICS + "/team"), 200);
        assertTrue(org.path("team").isNull());
        assertEquals(2, org.path("backlog").asInt());
        JsonNode network = expect(root.get(ANALYTICS + "/team?teamId=" + otherTeam), 200);
        assertEquals(0, network.path("backlog").asInt());
        assertEquals("VALIDATION_FAILED", expect(root.get(ANALYTICS + "/team?days=3"), 400).path("code").asString());
        assertEquals("VALIDATION_FAILED", expect(root.get(ANALYTICS + "/admin?days=500"), 400).path("code").asString());
    }

    @Test
    void theAuditorDashboardHoldsAuditFiguresOnly() throws Exception {
        createTicket(eve, "Cannot print the quarterly report");
        JsonNode dashboard = expect(audrey.get(ANALYTICS + "/auditor"), 200);
        assertTrue(dashboard.path("eventsLast24h").asInt() > 0, "the logins above are on the audit trail");
        assertFalse(dashboard.has("recentTickets"));
        assertFalse(dashboard.toString().contains("quarterly report"), "no ticket content for the auditor");
    }

    @Test
    void theReportIsACsvOfTheTicketsTheCallerMayAnalyseAndTheExportIsAudited() throws Exception {
        createTicket(eve, "=HYPERLINK(\"http://evil.example\",\"click\")");
        createTicket(eli, "Laptop battery drains fast");

        ResultActions response = lea.get(REPORT);
        response.andExpect(status().isOk());
        assertTrue(response.andReturn().getResponse().getContentType().startsWith("text/csv"));
        assertTrue(response.andReturn().getResponse().getHeader("Content-Disposition").contains("tickets-"));
        assertEquals("no-store", response.andReturn().getResponse().getHeader("Cache-Control"));
        String csv = response.andReturn().getResponse().getContentAsString();
        assertTrue(csv.contains("ticketNumber,title,type,status"));
        assertTrue(csv.contains("Laptop battery drains fast"));
        assertTrue(csv.contains("'=HYPERLINK"), "a title that looks like a formula is defanged");
        assertFalse(csv.contains("@example.com"), "no e-mail addresses in the report");

        long exports = jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'REPORT_EXPORTED'").query(Long.class).single();
        assertEquals(1, exports);

        assertEquals("VALIDATION_FAILED", expect(root.get(REPORT + "?from=2026-02-01&to=2026-01-01"), 400).path("code").asString());
        assertEquals("VALIDATION_FAILED", expect(root.get(REPORT + "?from=2020-01-01&to=2026-01-01"), 400).path("code").asString());
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'REPORT_EXPORTED'").query(Long.class).single(),
                "refused exports are not recorded as exports");
    }
}
