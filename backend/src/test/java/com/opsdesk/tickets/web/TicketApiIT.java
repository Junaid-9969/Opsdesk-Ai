package com.opsdesk.tickets.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import com.opsdesk.testsupport.TestData;
import com.opsdesk.tickets.service.AutoCloseService;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * The ticket API end to end: real HTTP layer (MockMvc), real security, real PostgreSQL (Testcontainers).
 * Needs Docker; runs with {@code ./mvnw verify}.
 */
class TicketApiIT extends AbstractIntegrationTest {

    private static final String TICKETS = "/api/v1/tickets";

    @Autowired
    private AutoCloseService autoClose;

    private UUID annId;
    private UUID lenaId;
    private UUID omarId;
    private ApiClient eve;
    private ApiClient max;
    private ApiClient ann;
    private ApiClient lena;
    private ApiClient omar;
    private ApiClient audrey;

    @BeforeEach
    void people() throws Exception {
        data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        data.user("max@example.com", "Max Employee", Role.EMPLOYEE);
        annId = data.user("ann@example.com", "Ann Agent", Role.AGENT);
        lenaId = data.user("lena@example.com", "Lena Lead", Role.TEAM_LEAD);
        omarId = data.user("omar@example.com", "Omar Other", Role.AGENT);
        data.user("audrey@example.com", "Audrey Auditor", Role.AUDITOR);
        data.member(TestData.DEFAULT_TEAM_ID, annId, TeamRole.MEMBER);
        data.member(TestData.DEFAULT_TEAM_ID, lenaId, TeamRole.LEAD);
        UUID otherTeam = data.team("Network Team");
        data.member(otherTeam, omarId, TeamRole.MEMBER);
        eve = loginAs("eve@example.com");
        max = loginAs("max@example.com");
        ann = loginAs("ann@example.com");
        lena = loginAs("lena@example.com");
        omar = loginAs("omar@example.com");
        audrey = loginAs("audrey@example.com");
    }

    // ---- helpers ----

    private JsonNode expect(ResultActions actions, int expectedStatus) throws Exception {
        actions.andExpect(status().is(expectedStatus));
        String content = actions.andReturn().getResponse().getContentAsString();
        return content == null || content.isEmpty() ? null : json.readTree(content);
    }

    private Map<String, Object> ticketBody(String title) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("description", "The description of '" + title + "' with enough detail to be useful.");
        body.put("ticketType", "INCIDENT");
        body.put("categoryId", TestData.DEFAULT_CATEGORY_ID.toString());
        body.put("impact", "MEDIUM");
        body.put("urgency", "MEDIUM");
        return body;
    }

    private String create(ApiClient as, String title) throws Exception {
        return expect(as.postJson(TICKETS, ticketBody(title)), 201).path("id").asString();
    }

    private JsonNode transition(ApiClient as, String id, String to, int expectedStatus) throws Exception {
        return expect(as.postJson(TICKETS + "/{id}/transitions", Map.of("to", to), id), expectedStatus);
    }

    private JsonNode transition(ApiClient as, String id, Map<String, Object> body, int expectedStatus) throws Exception {
        return expect(as.postJson(TICKETS + "/{id}/transitions", body, id), expectedStatus);
    }

    private JsonNode detail(ApiClient as, String id) throws Exception {
        return expect(as.get(TICKETS + "/{id}", id), 200);
    }

    private static Set<String> textsOf(JsonNode array, String field) {
        Set<String> values = new HashSet<>();
        for (JsonNode item : array) {
            values.add(item.path(field).asString());
        }
        return values;
    }

    /** NEW -> TRIAGED (accepted by Ann) -> IN_PROGRESS. */
    private String ticketInProgress(String title) throws Exception {
        String id = create(eve, title);
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        transition(ann, id, "IN_PROGRESS", 200);
        return id;
    }

    // ---- tests ----

    @Test
    void aRequesterCreatesATicketAndOnlyAuthorisedPeopleSeeIt() throws Exception {
        Map<String, Object> body = ticketBody("Printer on floor 3 jams");
        body.put("impact", "HIGH");
        body.put("urgency", "HIGH");
        ResultActions created = eve.postJson(TICKETS, body);
        created.andExpect(status().isCreated());
        JsonNode ticket = json.readTree(created.andReturn().getResponse().getContentAsString());
        String id = ticket.path("id").asString();

        assertTrue(ticket.path("ticketNumber").asString().matches("OPS-\\d{6}"));
        assertEquals("NEW", ticket.path("status").asString());
        assertEquals("CRITICAL", ticket.path("priority").asString());
        assertEquals("Eve Employee", ticket.path("requester").path("displayName").asString());
        assertEquals(TestData.DEFAULT_TEAM_ID.toString(), ticket.path("team").path("id").asString());
        assertTrue(created.andReturn().getResponse().getHeader("Location").endsWith(TICKETS + "/" + id));

        JsonNode mine = expect(eve.get(TICKETS), 200);
        assertEquals(1, mine.path("totalElements").asInt());
        assertEquals(id, mine.path("content").get(0).path("id").asString());

        assertEquals(0, expect(max.get(TICKETS), 200).path("totalElements").asInt());
        assertEquals("NOT_FOUND", expect(max.get(TICKETS + "/{id}", id), 404).path("code").asString());
        assertEquals("NOT_FOUND", expect(omar.get(TICKETS + "/{id}", id), 404).path("code").asString());
        expect(audrey.get(TICKETS), 403);

        JsonNode asAnn = detail(ann, id);
        assertTrue(asAnn.path("actions").path("canAcceptForSelf").asBoolean());
        assertTrue(asAnn.path("actions").path("canEdit").asBoolean());
        JsonNode asEve = detail(eve, id);
        assertFalse(asEve.path("actions").path("canEdit").asBoolean());
        assertTrue(asEve.path("actions").path("canCommentPublic").asBoolean());
    }

    @Test
    void invalidInputIsRejectedWithFieldErrors() throws Exception {
        Map<String, Object> body = ticketBody("ok");
        JsonNode error = expect(eve.postJson(TICKETS, body), 400);
        assertEquals("VALIDATION_FAILED", error.path("code").asString());
        assertEquals("title", error.path("fieldErrors").get(0).path("field").asString());

        Map<String, Object> badTag = ticketBody("A proper title");
        badTag.put("tags", java.util.List.of("fine", "not valid!"));
        assertEquals("tags", expect(eve.postJson(TICKETS, badTag), 400).path("fieldErrors").get(0).path("field").asString());
    }

    @Test
    void repeatingACreateWithTheSameIdempotencyKeyReturnsTheFirstTicket() throws Exception {
        String key = UUID.randomUUID().toString();
        Map<String, String> headers = Map.of("Idempotency-Key", key);
        ResultActions first = eve.postJsonWithHeaders(TICKETS, ticketBody("Network drops"), headers);
        first.andExpect(status().isCreated());
        ResultActions second = eve.postJsonWithHeaders(TICKETS, ticketBody("Network drops"), headers);
        second.andExpect(status().isCreated());
        String firstId = json.readTree(first.andReturn().getResponse().getContentAsString()).path("id").asString();
        String secondId = json.readTree(second.andReturn().getResponse().getContentAsString()).path("id").asString();
        assertEquals(firstId, secondId);
        assertEquals("true", second.andReturn().getResponse().getHeader("Idempotency-Replayed"));
        assertEquals(1, jdbc.sql("SELECT count(*) FROM tickets").query(Long.class).single());
    }

    @Test
    void theWholeLifecycleFromRequestToConfirmedClosure() throws Exception {
        String id = create(eve, "VPN login fails");

        JsonNode accepted = expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        assertEquals("TRIAGED", accepted.path("status").asString());
        assertEquals("Ann Agent", accepted.path("assignee").path("displayName").asString());
        assertEquals("CONFLICT", expect(lena.post(TICKETS + "/{id}/accept", id), 409).path("code").asString());

        assertEquals("IN_PROGRESS", transition(ann, id, "IN_PROGRESS", 200).path("status").asString());

        JsonNode missingMessage = transition(ann, id, "WAITING_FOR_USER", 400);
        assertEquals("comment", missingMessage.path("fieldErrors").get(0).path("field").asString());
        Map<String, Object> ask = new HashMap<>();
        ask.put("to", "WAITING_FOR_USER");
        ask.put("comment", "Please send the VPN client log.");
        assertEquals("WAITING_FOR_USER", transition(ann, id, ask, 200).path("status").asString());
        assertEquals(1, expect(eve.get(TICKETS + "/{id}/comments", id), 200).size());

        JsonNode reply = expect(eve.postJson(TICKETS + "/{id}/comments",
                Map.of("body", "Here is the log.", "visibility", "PUBLIC"), id), 201);
        assertEquals("Here is the log.", reply.path("body").asString());
        assertEquals("IN_PROGRESS", detail(ann, id).path("status").asString());

        JsonNode noSummary = transition(ann, id, "RESOLVED", 400);
        assertEquals("resolutionSummary", noSummary.path("fieldErrors").get(0).path("field").asString());
        Map<String, Object> resolve = new HashMap<>();
        resolve.put("to", "RESOLVED");
        resolve.put("resolutionSummary", "Reinstalled the VPN client.");
        JsonNode resolved = transition(ann, id, resolve, 200);
        assertEquals("RESOLVED", resolved.path("status").asString());
        assertEquals("Reinstalled the VPN client.", resolved.path("resolutionSummary").asString());
        Set<String> eveOptions = textsOf(detail(eve, id).path("allowedTransitions"), "to");
        assertEquals(Set.of("CLOSED", "REOPENED"), eveOptions);

        JsonNode closed = transition(eve, id, "CLOSED", 200);
        assertEquals("CLOSED", closed.path("status").asString());
        assertFalse(closed.path("closedAt").isNull());
        assertEquals("BUSINESS_RULE_VIOLATION", expect(eve.postJson(TICKETS + "/{id}/comments",
                Map.of("body", "One more thing", "visibility", "PUBLIC"), id), 422).path("code").asString());

        Set<String> types = textsOf(expect(ann.get(TICKETS + "/{id}/events", id), 200), "eventType");
        assertTrue(types.containsAll(Set.of("CREATED", "ASSIGNED", "STATUS_CHANGED", "COMMENT_ADDED", "RESOLVED", "CLOSED")),
                types.toString());
        assertNotEquals(0, jdbc.sql("SELECT count(*) FROM ticket_events WHERE ticket_id = CAST(:id AS uuid)")
                .param("id", id).query(Long.class).single());
    }

    @Test
    void aRequesterCanReopenAResolvedTicketWithAnExplanation() throws Exception {
        String id = ticketInProgress("Laptop battery drains");
        Map<String, Object> resolve = new HashMap<>();
        resolve.put("to", "RESOLVED");
        resolve.put("resolutionSummary", "Replaced the battery.");
        transition(ann, id, resolve, 200);

        assertEquals("comment", transition(eve, id, "REOPENED", 400).path("fieldErrors").get(0).path("field").asString());
        Map<String, Object> reopen = new HashMap<>();
        reopen.put("to", "REOPENED");
        reopen.put("comment", "It drains again after an hour.");
        JsonNode reopened = transition(eve, id, reopen, 200);
        assertEquals("REOPENED", reopened.path("status").asString());
        assertEquals(1, reopened.path("reopenCount").asInt());
        assertTrue(reopened.path("closedAt").isNull());
    }

    @Test
    void internalNotesAreInvisibleToTheRequester() throws Exception {
        String id = create(eve, "Keyboard keys stick");
        expect(ann.postJson(TICKETS + "/{id}/comments", Map.of("body", "Looks like a spill.", "visibility", "INTERNAL"), id), 201);
        expect(ann.postJson(TICKETS + "/{id}/comments", Map.of("body", "We are on it.", "visibility", "PUBLIC"), id), 201);

        assertEquals(2, expect(ann.get(TICKETS + "/{id}/comments", id), 200).size());
        JsonNode forEve = expect(eve.get(TICKETS + "/{id}/comments", id), 200);
        assertEquals(1, forEve.size());
        assertEquals("We are on it.", forEve.get(0).path("body").asString());
        assertEquals("ACCESS_DENIED", expect(eve.postJson(TICKETS + "/{id}/comments",
                Map.of("body", "sneaky", "visibility", "INTERNAL"), id), 403).path("code").asString());

        Set<String> staffEvents = textsOf(expect(ann.get(TICKETS + "/{id}/events", id), 200), "eventType");
        Set<String> eveEvents = textsOf(expect(eve.get(TICKETS + "/{id}/events", id), 200), "eventType");
        assertTrue(staffEvents.contains("INTERNAL_NOTE_ADDED"));
        assertFalse(eveEvents.contains("INTERNAL_NOTE_ADDED"));
    }

    @Test
    void employeesCannotWorkOnTickets() throws Exception {
        String id = create(eve, "Request a second monitor");
        expect(eve.post(TICKETS + "/{id}/accept", id), 403);
        expect(eve.patchJson(TICKETS + "/{id}", Map.of("title", "A different title"), id), 403);
        expect(eve.postJson(TICKETS + "/{id}/assignment", Map.of("assigneeId", annId.toString()), id), 403);
        int status = eve.postJson(TICKETS + "/{id}/transitions", Map.of("to", "TRIAGED"), id).andReturn().getResponse().getStatus();
        assertTrue(status >= 400 && status < 500, "status was " + status);
        assertEquals("NEW", detail(eve, id).path("status").asString());
    }

    @Test
    void aPriorityThatDiffersFromImpactAndUrgencyNeedsAReason() throws Exception {
        String id = create(eve, "Slow file share");
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);

        JsonNode rejected = expect(ann.patchJson(TICKETS + "/{id}", Map.of("priority", "CRITICAL"), id), 400);
        assertEquals("reason", rejected.path("fieldErrors").get(0).path("field").asString());

        Map<String, Object> withReason = new HashMap<>();
        withReason.put("priority", "CRITICAL");
        withReason.put("reason", "The CEO is blocked.");
        assertEquals("CRITICAL", expect(ann.patchJson(TICKETS + "/{id}", withReason, id), 200).path("priority").asString());

        Map<String, Object> impact = new HashMap<>();
        impact.put("impact", "LOW");
        impact.put("urgency", "LOW");
        assertEquals("LOW", expect(ann.patchJson(TICKETS + "/{id}", impact, id), 200).path("priority").asString());
        Set<String> types = textsOf(expect(ann.get(TICKETS + "/{id}/events", id), 200), "eventType");
        assertTrue(types.contains("PRIORITY_CHANGED"));
    }

    @Test
    void theTeamLeadAssignsAndTheAgentCannot() throws Exception {
        String id = create(eve, "Mailbox full");
        Map<String, Object> toAnn = new HashMap<>();
        toAnn.put("assigneeId", annId.toString());
        expect(ann.postJson(TICKETS + "/{id}/assignment", toAnn, id), 403);

        JsonNode assigned = expect(lena.postJson(TICKETS + "/{id}/assignment", toAnn, id), 200);
        assertEquals("TRIAGED", assigned.path("status").asString());
        assertEquals("Ann Agent", assigned.path("assignee").path("displayName").asString());

        Map<String, Object> toOmar = new HashMap<>();
        toOmar.put("assigneeId", omarId.toString());
        assertEquals("assigneeId", expect(lena.postJson(TICKETS + "/{id}/assignment", toOmar, id), 400)
                .path("fieldErrors").get(0).path("field").asString());

        Map<String, Object> unassign = new HashMap<>();
        unassign.put("assigneeId", null);
        assertTrue(expect(lena.postJson(TICKETS + "/{id}/assignment", unassign, id), 200).path("assignee").isNull());
    }

    @Test
    void aTicketInProgressCannotBeReturnedToTheQueue() throws Exception {
        String id = ticketInProgress("Wi-Fi drops");
        Map<String, Object> unassign = new HashMap<>();
        unassign.put("assigneeId", null);
        assertEquals("BUSINESS_RULE_VIOLATION",
                expect(lena.postJson(TICKETS + "/{id}/assignment", unassign, id), 422).path("code").asString());
    }

    @Test
    void ticketsCanBeLinkedFromEitherSideAndUnlinked() throws Exception {
        String a = create(eve, "Printer offline");
        String b = create(max, "Printer offline too");
        Map<String, Object> link = Map.of("relatedTicketId", b, "linkType", "RELATED");

        JsonNode linked = expect(ann.postJson(TICKETS + "/{id}/links", link, a), 200);
        assertEquals(1, linked.path("relatedTickets").size());
        assertEquals(1, detail(ann, b).path("relatedTickets").size());
        assertEquals(0, detail(eve, a).path("relatedTickets").size(), "Eve cannot see Max's ticket, so the link is hidden");
        assertEquals("CONFLICT", expect(ann.postJson(TICKETS + "/{id}/links", link, a), 409).path("code").asString());
        expect(ann.postJson(TICKETS + "/{id}/links", Map.of("relatedTicketId", a, "linkType", "RELATED"), a), 400);

        expect(ann.delete(TICKETS + "/{id}/links/{other}", a, b), 204);
        assertEquals(0, detail(ann, a).path("relatedTickets").size());
        expect(ann.delete(TICKETS + "/{id}/links/{other}", a, b), 404);
    }

    @Test
    void theListFiltersAndSearches() throws Exception {
        String printer = create(eve, "Printer on floor 3 jams");
        create(eve, "VPN login fails");
        expect(ann.post(TICKETS + "/{id}/accept", printer), 200);

        assertEquals(2, expect(ann.get(TICKETS), 200).path("totalElements").asInt());
        assertEquals(1, expect(ann.get(TICKETS + "?q=printer"), 200).path("totalElements").asInt());
        assertEquals(1, expect(ann.get(TICKETS + "?status=TRIAGED"), 200).path("totalElements").asInt());
        assertEquals(1, expect(ann.get(TICKETS + "?assignment=UNASSIGNED"), 200).path("totalElements").asInt());
        assertEquals(1, expect(ann.get(TICKETS + "?scope=ASSIGNED_TO_ME"), 200).path("totalElements").asInt());
        String number = detail(ann, printer).path("ticketNumber").asString();
        assertEquals(1, expect(ann.get(TICKETS + "?q=" + number), 200).path("totalElements").asInt());
        assertEquals(0, expect(ann.get(TICKETS + "?q=nonexistentword"), 200).path("totalElements").asInt());
        expect(ann.get(TICKETS + "?sort=password,asc"), 400);
        expect(eve.get(TICKETS + "?overdue=true"), 403);
    }

    @Test
    void resolvedTicketsCloseAutomaticallyAfterTheConfiguredDays() throws Exception {
        String old = ticketInProgress("Old resolved ticket");
        String recent = ticketInProgress("Recently resolved ticket");
        for (String id : new String[] {old, recent}) {
            Map<String, Object> resolve = new HashMap<>();
            resolve.put("to", "RESOLVED");
            resolve.put("resolutionSummary", "Fixed.");
            transition(ann, id, resolve, 200);
        }
        jdbc.sql("UPDATE tickets SET resolved_at = now() - interval '6 days' WHERE id = CAST(:id AS uuid)").param("id", old).update();

        assertEquals(1, autoClose.closeDue());
        assertEquals("CLOSED", detail(ann, old).path("status").asString());
        assertEquals("RESOLVED", detail(ann, recent).path("status").asString());
        Set<String> types = textsOf(expect(ann.get(TICKETS + "/{id}/events", old), 200), "eventType");
        assertTrue(types.contains("AUTO_CLOSED"));
        assertEquals(0, autoClose.closeDue(), "a second run finds nothing left to close");
    }
}
