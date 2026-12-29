package com.opsdesk.sla;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.security.Permission;
import com.opsdesk.security.Role;
import com.opsdesk.sla.service.SlaCheckService;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import com.opsdesk.testsupport.TestData;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * SLA policies, business calendars, the clocks of real tickets and the scheduled check, through the real security chain
 * and a real PostgreSQL. Needs Docker; runs with {@code ./mvnw verify}.
 */
class SlaApiIT extends AbstractIntegrationTest {

    private static final String POLICIES = "/api/v1/sla/policies";
    private static final String CALENDARS = "/api/v1/sla/calendars";
    private static final String TICKETS = "/api/v1/tickets";

    @Autowired
    private SlaCheckService slaCheck;

    private UUID leaId;
    private ApiClient root;
    private ApiClient ann;
    private ApiClient lea;
    private ApiClient eve;
    private ApiClient audrey;

    @BeforeEach
    void people() throws Exception {
        data.user("root@example.com", "Rita Root", Role.ADMIN);
        data.member(TestData.DEFAULT_TEAM_ID, data.user("ann@example.com", "Ann Agent", Role.AGENT),
                com.opsdesk.teams.TeamRole.MEMBER);
        leaId = data.user("lea@example.com", "Lea Lead", Role.TEAM_LEAD);
        data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        data.user("audrey@example.com", "Audrey Auditor", Role.AUDITOR);
        root = loginAs("root@example.com");
        ann = loginAs("ann@example.com");
        lea = loginAs("lea@example.com");
        eve = loginAs("eve@example.com");
        audrey = loginAs("audrey@example.com");
    }

    // ---- helpers ----

    private JsonNode expect(ResultActions actions, int expectedStatus) throws Exception {
        actions.andExpect(status().is(expectedStatus));
        String content = actions.andReturn().getResponse().getContentAsString();
        return content == null || content.isEmpty() ? null : json.readTree(content);
    }

    private Map<String, Object> calendarBody(String name, String zone, String start, String end) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("timezone", zone);
        body.put("workDays", List.of(1, 2, 3, 4, 5));
        body.put("startTime", start);
        body.put("endTime", end);
        body.put("holidays", List.of(Map.of("date", "2027-01-26", "name", "Republic Day")));
        return body;
    }

    private Map<String, Object> policyBody(String name, String type, String priority, Object calendarId, int firstResponse,
                                           int resolution, boolean active) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("ticketType", type);
        body.put("priority", priority);
        body.put("businessCalendarId", calendarId);
        body.put("firstResponseMinutes", firstResponse);
        body.put("resolutionMinutes", resolution);
        body.put("escalationThresholdPercent", 80);
        body.put("active", active);
        return body;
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

    private JsonNode detail(ApiClient as, String id) throws Exception {
        return expect(as.get(TICKETS + "/{id}", id), 200);
    }

    private long ticketEvents(String ticketId, String type) {
        return jdbc.sql("SELECT count(*) FROM ticket_events WHERE ticket_id = CAST(:id AS uuid) AND event_type = :type")
                .param("id", ticketId).param("type", type).query(Long.class).single();
    }

    // ---- permissions ----

    @Test
    void policiesAndCalendarsAreReadableBySlaViewersOnly() throws Exception {
        assertEquals("ACCESS_DENIED", expect(eve.get(POLICIES), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(audrey.get(POLICIES), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(eve.get(CALENDARS), 403).path("code").asString());
        for (ApiClient viewer : List.of(ann, lea, root)) {
            assertEquals(8, expect(viewer.get(POLICIES), 200).size()); // the eight policies of the reference data
            assertEquals(1, expect(viewer.get(CALENDARS), 200).size());
        }
        assertEquals(401, anonymousStatus());
    }

    private int anonymousStatus() throws Exception {
        ResultActions result = anonymous().get(POLICIES);
        return result.andReturn().getResponse().getStatus();
    }

    @Test
    void writingNeedsSlaManageWhichATeamLeadOnlyGetsByGrant() throws Exception {
        Map<String, Object> calendar = calendarBody("Pune office", "Asia/Kolkata", "09:30", "18:00");
        assertEquals("ACCESS_DENIED", expect(ann.postJson(CALENDARS, calendar), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(lea.postJson(CALENDARS, calendar), 403).path("code").asString());

        data.grant(leaId, Permission.SLA_MANAGE);
        // the grant is effective on the very next request, no new login needed
        assertEquals(201, lea.postJson(CALENDARS, calendar).andReturn().getResponse().getStatus());
    }

    // ---- calendars ----

    @Test
    void anAdministratorManagesBusinessCalendars() throws Exception {
        ResultActions created = root.postJson(CALENDARS, calendarBody("Pune office", "Asia/Kolkata", "09:30", "18:00"));
        created.andExpect(status().isCreated());
        JsonNode calendar = json.readTree(created.andReturn().getResponse().getContentAsString());
        String id = calendar.path("id").asString();
        assertTrue(created.andReturn().getResponse().getHeader("Location").endsWith(id));
        assertEquals("Asia/Kolkata", calendar.path("timezone").asString());
        assertEquals("09:30", calendar.path("startTime").asString());
        assertEquals(5, calendar.path("workDays").size());
        assertEquals("2027-01-26", calendar.path("holidays").path(0).path("date").asString());

        Map<String, Object> change = calendarBody("Pune office", "Asia/Kolkata", "08:00", "16:00");
        change.put("workDays", List.of(1, 2, 3, 4, 5, 6));
        change.put("holidays", List.of());
        JsonNode updated = expect(root.putJson(CALENDARS + "/{id}", change, id), 200);
        assertEquals("08:00", updated.path("startTime").asString());
        assertEquals(6, updated.path("workDays").size());
        assertEquals(0, updated.path("holidays").size());
        assertEquals(2, expect(root.get(CALENDARS), 200).size());

        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'CALENDAR_CREATED'")
                .query(Long.class).single());
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'CALENDAR_UPDATED'")
                .query(Long.class).single());
        assertEquals(404, root.putJson(CALENDARS + "/{id}", change, UUID.randomUUID()).andReturn().getResponse().getStatus());
    }

    @Test
    void invalidCalendarsAreRejectedWithTheOffendingField() throws Exception {
        assertEquals("timezone", expect(root.postJson(CALENDARS, calendarBody("Bad zone", "+02:00", "09:00", "17:00")), 400)
                .path("fieldErrors").path(0).path("field").asString());
        assertEquals("startTime", expect(root.postJson(CALENDARS, calendarBody("Bad time", "UTC", "9:00", "17:00")), 400)
                .path("fieldErrors").path(0).path("field").asString());
        assertEquals("endTime", expect(root.postJson(CALENDARS, calendarBody("Backwards", "UTC", "17:00", "09:00")), 400)
                .path("fieldErrors").path(0).path("field").asString());
        // names are unique, ignoring case; the reference calendar is "Standard business hours"
        assertEquals("name", expect(root.postJson(CALENDARS, calendarBody("STANDARD business HOURS", "UTC", "09:00", "17:00")), 400)
                .path("fieldErrors").path(0).path("field").asString());
        Map<String, Object> noDays = calendarBody("No days", "UTC", "09:00", "17:00");
        noDays.put("workDays", List.of());
        expect(root.postJson(CALENDARS, noDays), 400);
    }

    // ---- policies ----

    @Test
    void thereIsOnlyOneActivePolicyPerTypeAndPriority() throws Exception {
        // INCIDENT / HIGH is already covered by the reference data
        Map<String, Object> second = policyBody("Incident high, strict", "INCIDENT", "HIGH", null, 10, 120, true);
        JsonNode conflict = expect(root.postJson(POLICIES, second), 409);
        assertEquals("CONFLICT", conflict.path("code").asString());
        assertTrue(conflict.path("message").asString().contains("Incident / High"), conflict.path("message").asString());

        // saved as inactive it is fine ...
        second.put("active", false);
        JsonNode created = expect(root.postJson(POLICIES, second), 201);
        String id = created.path("id").asString();
        assertFalse(created.path("active").asBoolean());
        assertTrue(created.path("businessCalendarId").isNull());

        // ... but it cannot be switched on while the other one is active
        second.put("active", true);
        expect(root.putJson(POLICIES + "/{id}", second, id), 409);

        // deactivate the old one first, then the new one can take over
        JsonNode old = null;
        for (JsonNode policy : expect(root.get(POLICIES), 200)) {
            if (policy.path("name").asString().equals("Incident / High")) {
                old = policy;
            }
        }
        assertNotNull(old);
        Map<String, Object> deactivate = policyBody(old.path("name").asString(), "INCIDENT", "HIGH",
                old.path("businessCalendarId").asString(), old.path("firstResponseMinutes").asInt(),
                old.path("resolutionMinutes").asInt(), false);
        expect(root.putJson(POLICIES + "/{id}", deactivate, old.path("id").asString()), 200);
        JsonNode activated = expect(root.putJson(POLICIES + "/{id}", second, id), 200);
        assertTrue(activated.path("active").asBoolean());

        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'SLA_POLICY_CREATED'")
                .query(Long.class).single());
        assertEquals(2, jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'SLA_POLICY_UPDATED'")
                .query(Long.class).single());
    }

    @Test
    void invalidPoliciesAreRejected() throws Exception {
        assertEquals("resolutionMinutes", expect(root.postJson(POLICIES,
                policyBody("Backwards", "INCIDENT", "LOW", null, 120, 60, false)), 400)
                .path("fieldErrors").path(0).path("field").asString());
        assertEquals("businessCalendarId", expect(root.postJson(POLICIES,
                policyBody("Ghost calendar", "INCIDENT", "LOW", UUID.randomUUID().toString(), 10, 60, false)), 400)
                .path("fieldErrors").path(0).path("field").asString());
        assertEquals("name", expect(root.postJson(POLICIES,
                policyBody("incident / LOW", "SERVICE_REQUEST", "LOW", null, 10, 60, false)), 400)
                .path("fieldErrors").path(0).path("field").asString());
        Map<String, Object> missing = policyBody("Missing fields", "INCIDENT", "LOW", null, 10, 60, false);
        missing.remove("escalationThresholdPercent");
        expect(root.postJson(POLICIES, missing), 400);
    }

    // ---- clocks of real tickets ----

    @Test
    void aNewTicketStartsItsClocksFromThePolicyOfItsTypeAndPriority() throws Exception {
        String id = createTicket(eve, "Printer on floor 3 is jammed");
        JsonNode sla = detail(eve, id).path("sla");
        assertEquals("Incident / Medium", sla.path("policyName").asString());
        assertEquals("ON_TRACK", sla.path("state").asString());
        assertFalse(sla.path("paused").asBoolean());
        assertFalse(sla.path("firstResponse").path("dueAt").isNull());
        assertFalse(sla.path("resolution").path("dueAt").isNull());
        assertTrue(sla.path("resolution").path("remainingMinutes").asLong() > 0);
    }

    @Test
    void waitingForTheRequesterPausesTheResolutionClockAndTheReplyResumesIt() throws Exception {
        String id = createTicket(eve, "VPN drops every ten minutes");
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        expect(ann.postJson(TICKETS + "/{id}/transitions", Map.of("to", "IN_PROGRESS"), id), 200);
        assertFalse(detail(ann, id).path("sla").path("paused").asBoolean());

        Map<String, Object> ask = new HashMap<>();
        ask.put("to", "WAITING_FOR_USER");
        ask.put("comment", "Please send the VPN client log.");
        expect(ann.postJson(TICKETS + "/{id}/transitions", ask, id), 200);
        JsonNode paused = detail(ann, id).path("sla");
        assertTrue(paused.path("paused").asBoolean());
        assertEquals("PAUSED", paused.path("resolution").path("state").asString());
        assertEquals(1, ticketEvents(id, "SLA_PAUSED"));
        // the first response was given by the public comment that came with the question
        assertEquals("MET", paused.path("firstResponse").path("state").asString());

        expect(eve.postJson(TICKETS + "/{id}/comments", Map.of("body", "Here is the log.", "visibility", "PUBLIC"), id), 201);
        JsonNode resumed = detail(ann, id).path("sla");
        assertFalse(resumed.path("paused").asBoolean());
        assertEquals(1, ticketEvents(id, "SLA_RESUMED"));
    }

    @Test
    void theScheduledCheckBreachesAnOverdueClockExactlyOnce() throws Exception {
        String id = createTicket(eve, "Shared drive is read-only");
        jdbc.sql("""
                        UPDATE ticket_sla SET res_due_at = :due, res_warn_at = :warn
                         WHERE ticket_id = CAST(:id AS uuid)
                        """)
                .param("due", java.sql.Timestamp.from(Instant.now().minus(5, ChronoUnit.MINUTES)))
                .param("warn", java.sql.Timestamp.from(Instant.now().minus(65, ChronoUnit.MINUTES)))
                .param("id", id)
                .update();

        assertTrue(slaCheck.check() >= 1);
        JsonNode sla = detail(ann, id).path("sla");
        assertEquals("BREACHED", sla.path("resolution").path("state").asString());
        assertEquals("BREACHED", sla.path("state").asString());
        assertEquals(1, ticketEvents(id, "SLA_BREACHED"));

        assertEquals(0, slaCheck.check()); // nothing left to do: the transition is announced once
        assertEquals(1, ticketEvents(id, "SLA_BREACHED"));
    }
}
