package com.opsdesk.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import com.opsdesk.testsupport.TestData;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * Administration end to end: users, teams, categories, settings, audit trail and system status, through the real
 * security chain and a real PostgreSQL. Needs Docker; runs with {@code ./mvnw verify}.
 */
class AdminApiIT extends AbstractIntegrationTest {

    private static final String USERS = "/api/v1/admin/users";
    private static final String TEAMS = "/api/v1/teams";
    private static final String CATEGORIES = "/api/v1/admin/categories";
    private static final String SETTINGS = "/api/v1/admin/settings";
    private static final String AUDIT = "/api/v1/audit/events";
    private static final String TICKETS = "/api/v1/tickets";
    private static final String NEW_PASSWORD = "An0ther-Str0ng-Pass!";

    private UUID rootId;
    private UUID annId;
    private UUID leaId;
    private UUID eveId;
    private ApiClient root;
    private ApiClient ann;
    private ApiClient eve;
    private ApiClient audrey;

    @BeforeEach
    void people() throws Exception {
        rootId = data.user("root@example.com", "Rita Root", Role.ADMIN);
        annId = data.user("ann@example.com", "Ann Agent", Role.AGENT);
        leaId = data.user("lea@example.com", "Lea Lead", Role.TEAM_LEAD);
        eveId = data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        data.user("audrey@example.com", "Audrey Auditor", Role.AUDITOR);
        root = loginAs("root@example.com");
        ann = loginAs("ann@example.com");
        eve = loginAs("eve@example.com");
        audrey = loginAs("audrey@example.com");
    }

    // ---- helpers ----

    private JsonNode expect(ResultActions actions, int expectedStatus) throws Exception {
        actions.andExpect(status().is(expectedStatus));
        String content = actions.andReturn().getResponse().getContentAsString();
        return content == null || content.isEmpty() ? null : json.readTree(content);
    }

    private static String code(JsonNode error) {
        return error.path("code").asString();
    }

    private static String firstFieldError(JsonNode error) {
        return error.path("fieldErrors").path(0).path("field").asString();
    }

    private Map<String, Object> updateBody(String name, String status, List<String> roles, List<String> extra) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("displayName", name);
        body.put("status", status);
        body.put("roles", roles);
        body.put("extraPermissions", extra);
        return body;
    }

    private JsonNode adminUser(UUID id) throws Exception {
        return expect(root.get(USERS + "/{id}", id), 200);
    }

    private long auditCount(String action) {
        return jdbc.sql("SELECT count(*) FROM audit_events WHERE action = :a").param("a", action)
                .query(Long.class).single();
    }

    // ---- users ----

    @Test
    void onlyAdministratorsCanUseTheUserAdministration() throws Exception {
        assertEquals("ACCESS_DENIED", code(expect(eve.get(USERS), 403)));
        assertEquals("ACCESS_DENIED", code(expect(ann.get(USERS), 403)));
        assertEquals("ACCESS_DENIED", code(expect(audrey.get(USERS), 403)));
        JsonNode page = expect(root.get(USERS), 200);
        assertEquals(5, page.path("totalElements").asInt());
        // nothing secret in the response
        String text = page.toString();
        assertFalse(text.contains("passwordHash") || text.contains("password_hash") || text.contains("{bcrypt}"));
    }

    @Test
    void aNewAccountHasATemporaryPasswordThatMustBeChanged() throws Exception {
        Map<String, Object> body = Map.of("email", "Nina.New@Example.com", "displayName", "Nina New",
                "roles", List.of("AGENT"), "temporaryPassword", TestData.PASSWORD);
        JsonNode created = expect(root.postJson(USERS, body), 201);
        assertEquals("nina.new@example.com", created.path("email").asString());
        assertTrue(created.path("mustChangePassword").asBoolean());
        assertEquals("AGENT", created.path("roles").path(0).asString());

        ApiClient nina = ApiClient.login(mvc, json, "nina.new@example.com", TestData.PASSWORD);
        assertEquals("PASSWORD_CHANGE_REQUIRED", code(expect(nina.get(TICKETS), 403)));

        assertEquals(1, auditCount("USER_CREATED"));
        long leaks = jdbc.sql("SELECT count(*) FROM audit_events WHERE summary LIKE :p OR details LIKE :p")
                .param("p", "%" + TestData.PASSWORD + "%").query(Long.class).single();
        assertEquals(0, leaks, "the temporary password must never reach the audit trail");
    }

    @Test
    void creatingAnAccountValidatesEmailRolesAndPassword() throws Exception {
        Map<String, Object> duplicate = Map.of("email", "ANN@example.com", "displayName", "Another Ann",
                "roles", List.of("AGENT"), "temporaryPassword", TestData.PASSWORD);
        assertEquals("email", firstFieldError(expect(root.postJson(USERS, duplicate), 400)));

        Map<String, Object> weak = Map.of("email", "weak@example.com", "displayName", "Weak Pass",
                "roles", List.of("AGENT"), "temporaryPassword", "short");
        assertEquals("temporaryPassword", firstFieldError(expect(root.postJson(USERS, weak), 400)));

        Map<String, Object> noRole = Map.of("email", "norole@example.com", "displayName", "No Role",
                "roles", List.of(), "temporaryPassword", TestData.PASSWORD);
        assertEquals("roles", firstFieldError(expect(root.postJson(USERS, noRole), 400)));

        Map<String, Object> auditorPlus = Map.of("email", "mixed@example.com", "displayName", "Mixed Roles",
                "roles", List.of("AUDITOR", "AGENT"), "temporaryPassword", TestData.PASSWORD);
        assertEquals("roles", firstFieldError(expect(root.postJson(USERS, auditorPlus), 400)));
    }

    @Test
    void roleChangesTakeEffectOnTheNextRequestWithoutANewSignIn() throws Exception {
        assertEquals("ACCESS_DENIED", code(expect(ann.get(USERS), 403)));
        expect(root.putJson(USERS + "/{id}", updateBody("Ann Agent", "ACTIVE", List.of("ADMIN"), List.of()), annId), 200);
        expect(ann.get(USERS), 200);
        expect(root.putJson(USERS + "/{id}", updateBody("Ann Agent", "ACTIVE", List.of("AGENT"), List.of()), annId), 200);
        assertEquals("ACCESS_DENIED", code(expect(ann.get(USERS), 403)));
        assertEquals(2, auditCount("USER_ROLES_CHANGED"));
    }

    @Test
    void onlyLowRiskPermissionsCanBeGrantedIndividually() throws Exception {
        JsonNode rejected = expect(root.putJson(USERS + "/{id}",
                updateBody("Ann Agent", "ACTIVE", List.of("AGENT"), List.of("USER_MANAGE")), annId), 400);
        assertEquals("extraPermissions", firstFieldError(rejected));

        JsonNode granted = expect(root.putJson(USERS + "/{id}",
                updateBody("Ann Agent", "ACTIVE", List.of("AGENT"), List.of("SLA_MANAGE", "TEAM_VIEW")), annId), 200);
        // TEAM_VIEW comes with the agent role already, so only the real extra is stored
        assertEquals(1, granted.path("extraPermissions").size());
        assertEquals("SLA_MANAGE", granted.path("extraPermissions").path(0).asString());
        assertEquals(1, auditCount("USER_PERMISSIONS_CHANGED"));

        JsonNode auditorExtra = expect(root.putJson(USERS + "/{id}",
                updateBody("Audrey Auditor", "ACTIVE", List.of("AUDITOR"), List.of("KB_EDIT")),
                jdbc.sql("SELECT id FROM users WHERE email = 'audrey@example.com'").query(UUID.class).single()), 400);
        assertEquals("extraPermissions", firstFieldError(auditorExtra));
    }

    @Test
    void disablingAnAccountEndsItsSessionsAndBlocksNewSignIns() throws Exception {
        expect(eve.get(TICKETS), 200);
        expect(root.putJson(USERS + "/{id}", updateBody("Eve Employee", "DISABLED", List.of("EMPLOYEE"), List.of()), eveId), 200);
        assertEquals("AUTHENTICATION_REQUIRED", code(expect(eve.get(TICKETS), 401)));
        ApiClient again = anonymous();
        assertEquals("INVALID_CREDENTIALS", code(expect(
                again.postJson("/api/v1/auth/login", Map.of("email", "eve@example.com", "password", TestData.PASSWORD)), 401)));
        assertEquals(1, auditCount("USER_DISABLED"));

        expect(root.putJson(USERS + "/{id}", updateBody("Eve Employee", "ACTIVE", List.of("EMPLOYEE"), List.of()), eveId), 200);
        loginAs("eve@example.com");
        assertEquals(1, auditCount("USER_ENABLED"));
    }

    @Test
    void administratorsCannotLockThemselvesOutOrRemoveTheLastOne() throws Exception {
        assertEquals("BUSINESS_RULE_VIOLATION", code(expect(root.putJson(USERS + "/{id}",
                updateBody("Rita Root", "DISABLED", List.of("ADMIN"), List.of()), rootId), 422)));
        assertEquals("BUSINESS_RULE_VIOLATION", code(expect(root.putJson(USERS + "/{id}",
                updateBody("Rita Root", "ACTIVE", List.of("AGENT"), List.of()), rootId), 422)));
        // renaming oneself is fine
        expect(root.putJson(USERS + "/{id}", updateBody("Rita R. Root", "ACTIVE", List.of("ADMIN"), List.of()), rootId), 200);

        // with a second administrator, either can be demoted by the other, but never both
        UUID second = data.user("second@example.com", "Sam Second", Role.ADMIN);
        expect(root.putJson(USERS + "/{id}", updateBody("Sam Second", "ACTIVE", List.of("AGENT"), List.of()), second), 200);
        assertEquals("BUSINESS_RULE_VIOLATION", code(expect(root.putJson(USERS + "/{id}",
                updateBody("Rita R. Root", "ACTIVE", List.of("AGENT"), List.of()), rootId), 422)));
    }

    @Test
    void resettingAPasswordEndsSessionsAndForcesAChange() throws Exception {
        expect(eve.get(TICKETS), 200);
        expect(root.postJson(USERS + "/{id}/reset-password", Map.of("temporaryPassword", NEW_PASSWORD), eveId), 204);
        assertEquals("AUTHENTICATION_REQUIRED", code(expect(eve.get(TICKETS), 401)));

        ApiClient again = ApiClient.login(mvc, json, "eve@example.com", NEW_PASSWORD);
        assertEquals("PASSWORD_CHANGE_REQUIRED", code(expect(again.get(TICKETS), 403)));
        assertTrue(adminUser(eveId).path("mustChangePassword").asBoolean());

        assertEquals(1, auditCount("USER_PASSWORD_RESET"));
        long leaks = jdbc.sql("SELECT count(*) FROM audit_events WHERE summary LIKE :p OR details LIKE :p")
                .param("p", "%" + NEW_PASSWORD + "%").query(Long.class).single();
        assertEquals(0, leaks);
        assertEquals("ACCESS_DENIED", code(expect(eve.postJson(USERS + "/{id}/reset-password",
                Map.of("temporaryPassword", NEW_PASSWORD), annId), 403)));
    }

    @Test
    void theUserListSearchesFiltersSortsAndPagesSafely() throws Exception {
        assertEquals(1, expect(root.get(USERS + "?q=ann"), 200).path("totalElements").asInt());
        assertEquals(1, expect(root.get(USERS + "?role=AUDITOR"), 200).path("totalElements").asInt());
        assertEquals(0, expect(root.get(USERS + "?status=DISABLED"), 200).path("totalElements").asInt());
        // LIKE wildcards in the search text are literal characters
        assertEquals(0, expect(root.get(USERS + "?q=%25"), 200).path("totalElements").asInt());
        assertEquals(0, expect(root.get(USERS + "?q=_"), 200).path("totalElements").asInt());

        JsonNode firstPage = expect(root.get(USERS + "?size=2&page=0&sort=email,asc"), 200);
        assertEquals(2, firstPage.path("content").size());
        assertEquals(3, firstPage.path("totalPages").asInt());
        assertEquals("ann@example.com", firstPage.path("content").path(0).path("email").asString());
        assertEquals("VALIDATION_FAILED", code(expect(root.get(USERS + "?sort=passwordHash"), 400)));
        assertEquals("VALIDATION_FAILED", code(expect(root.get(USERS + "?size=500"), 400)));
    }

    // ---- teams ----

    @Test
    void teamsCanBeCreatedAndTheirMembersManaged() throws Exception {
        JsonNode team = expect(root.postJson(TEAMS, Map.of("name", "Network Team", "description", "Routers and Wi-Fi")), 201);
        String id = team.path("id").asString();
        assertTrue(team.path("active").asBoolean());
        assertEquals("VALIDATION_FAILED", code(expect(root.postJson(TEAMS, Map.of("name", "network team")), 400)));

        List<Map<String, String>> members = List.of(
                Map.of("userId", annId.toString(), "teamRole", "MEMBER"),
                Map.of("userId", leaId.toString(), "teamRole", "LEAD"));
        JsonNode saved = expect(root.putJson(TEAMS + "/{id}/members", Map.of("members", members), id), 200);
        assertEquals(2, saved.size());
        assertEquals("LEAD", saved.path(0).path("teamRole").asString(), "leads are listed first");

        JsonNode listed = expect(root.get(TEAMS), 200);
        JsonNode mine = null;
        for (JsonNode t : listed) {
            if (id.equals(t.path("id").asString())) {
                mine = t;
            }
        }
        assertNotNull(mine);
        assertEquals(2, mine.path("memberCount").asInt());
        assertEquals("Lea Lead", mine.path("leads").path(0).path("displayName").asString());
        assertEquals(1, auditCount("TEAM_MEMBERS_CHANGED"));

        // members see their team, outsiders do not
        ApiClient annAgain = loginAs("ann@example.com");
        assertEquals(2, expect(annAgain.get(TEAMS + "/{id}/members", id), 200).size());
        assertEquals("ACCESS_DENIED", code(expect(eve.get(TEAMS + "/{id}/members", id), 403)));
        data.user("omar@example.com", "Omar Other", Role.AGENT);
        assertEquals("NOT_FOUND", code(expect(loginAs("omar@example.com").get(TEAMS + "/{id}/members", id), 404)));
        // only administrators change teams
        assertEquals("ACCESS_DENIED", code(expect(ann.postJson(TEAMS, Map.of("name", "Sneaky Team")), 403)));
    }

    @Test
    void membersMustBeActiveSupportStaffAndLeadsNeedTheLeadRole() throws Exception {
        String id = expect(root.postJson(TEAMS, Map.of("name", "Field Team")), 201).path("id").asString();
        assertEquals("members", firstFieldError(expect(root.putJson(TEAMS + "/{id}/members", Map.of("members",
                List.of(Map.of("userId", annId.toString(), "teamRole", "LEAD"))), id), 400)));
        assertEquals("members", firstFieldError(expect(root.putJson(TEAMS + "/{id}/members", Map.of("members",
                List.of(Map.of("userId", eveId.toString(), "teamRole", "MEMBER"))), id), 400)));
        UUID gone = data.user("gone@example.com", "Gone Agent", Role.AGENT);
        data.disable(gone);
        assertEquals("members", firstFieldError(expect(root.putJson(TEAMS + "/{id}/members", Map.of("members",
                List.of(Map.of("userId", gone.toString(), "teamRole", "MEMBER"))), id), 400)));
        assertEquals("members", firstFieldError(expect(root.putJson(TEAMS + "/{id}/members", Map.of("members",
                List.of(Map.of("userId", annId.toString(), "teamRole", "MEMBER"),
                        Map.of("userId", annId.toString(), "teamRole", "MEMBER"))), id), 400)));
    }

    @Test
    void aMemberWhoStillHoldsOpenTicketsCannotBeRemovedAndTheTeamCannotBeSwitchedOff() throws Exception {
        String team = TestData.DEFAULT_TEAM_ID.toString();
        expect(root.putJson(TEAMS + "/{id}/members", Map.of("members", List.of(
                Map.of("userId", annId.toString(), "teamRole", "MEMBER"),
                Map.of("userId", leaId.toString(), "teamRole", "LEAD"))), team), 200);

        ApiClient lea = loginAs("lea@example.com");
        Map<String, Object> ticket = new LinkedHashMap<>();
        ticket.put("title", "Printer on the second floor is jammed");
        ticket.put("description", "The printer jams every time somebody prints double sided.");
        ticket.put("ticketType", "INCIDENT");
        ticket.put("categoryId", TestData.DEFAULT_CATEGORY_ID.toString());
        ticket.put("impact", "MEDIUM");
        ticket.put("urgency", "MEDIUM");
        String ticketId = expect(eve.postJson(TICKETS, ticket), 201).path("id").asString();
        expect(lea.postJson(TICKETS + "/{id}/assignment", Map.of("assigneeId", annId.toString()), ticketId), 200);

        JsonNode members = expect(root.get(TEAMS + "/{id}/members", team), 200);
        long annOpen = -1;
        for (JsonNode m : members) {
            if (annId.toString().equals(m.path("userId").asString())) {
                annOpen = m.path("openTickets").asLong();
            }
        }
        assertEquals(1, annOpen);

        JsonNode blocked = expect(root.putJson(TEAMS + "/{id}/members", Map.of("members",
                List.of(Map.of("userId", leaId.toString(), "teamRole", "LEAD"))), team), 422);
        assertEquals("BUSINESS_RULE_VIOLATION", code(blocked));
        assertTrue(blocked.path("message").asString().contains("Ann Agent (1)"));

        // the default team of an active category cannot be switched off either
        assertEquals("BUSINESS_RULE_VIOLATION", code(expect(root.putJson(TEAMS + "/{id}",
                Map.of("name", "Service Desk", "active", false), team), 422)));
    }

    // ---- categories ----

    @Test
    void categoriesNeedAnActiveDefaultTeamAndNeverLeaveATicketTypeWithoutOne() throws Exception {
        Map<String, Object> noTeam = Map.of("name", "Hardware", "ticketType", "INCIDENT");
        assertEquals("defaultTeamId", firstFieldError(expect(root.postJson(CATEGORIES, noTeam), 400)));

        Map<String, Object> hardware = new LinkedHashMap<>();
        hardware.put("name", "Hardware");
        hardware.put("ticketType", "INCIDENT");
        hardware.put("defaultTeamId", TestData.DEFAULT_TEAM_ID.toString());
        JsonNode created = expect(root.postJson(CATEGORIES, hardware), 201);
        assertEquals("Hardware", created.path("name").asString());
        assertEquals("name", firstFieldError(expect(root.postJson(CATEGORIES, hardware), 400)));

        // employees see active categories of the type, without the internal routing
        JsonNode forEve = expect(eve.get("/api/v1/categories?ticketType=INCIDENT"), 200);
        Set<String> names = new HashSet<>();
        for (JsonNode c : forEve) {
            names.add(c.path("name").asString());
            assertTrue(c.path("defaultTeam").isNull(), "employees do not see the routing");
        }
        assertEquals(Set.of("General", "Hardware"), names);
        assertEquals("Service Desk", expect(ann.get("/api/v1/categories?ticketType=INCIDENT"), 200)
                .path(0).path("defaultTeam").path("name").asString());

        // "General" is the only category for service requests: it cannot be switched off yet
        Map<String, Object> off = new LinkedHashMap<>();
        off.put("name", "General");
        off.put("defaultTeamId", TestData.DEFAULT_TEAM_ID.toString());
        off.put("active", false);
        JsonNode blocked = expect(root.putJson(CATEGORIES + "/{id}", off, TestData.DEFAULT_CATEGORY_ID), 422);
        assertTrue(blocked.path("message").asString().contains("service request"));

        Map<String, Object> requests = new LinkedHashMap<>();
        requests.put("name", "Software requests");
        requests.put("ticketType", "SERVICE_REQUEST");
        requests.put("defaultTeamId", TestData.DEFAULT_TEAM_ID.toString());
        expect(root.postJson(CATEGORIES, requests), 201);
        expect(root.putJson(CATEGORIES + "/{id}", off, TestData.DEFAULT_CATEGORY_ID), 200);
        Set<String> after = new HashSet<>();
        for (JsonNode c : expect(eve.get("/api/v1/categories"), 200)) {
            after.add(c.path("name").asString());
        }
        assertFalse(after.contains("General"));
        assertEquals(1, auditCount("CATEGORY_UPDATED"));
        assertEquals(2, auditCount("CATEGORY_CREATED"));
        assertEquals("ACCESS_DENIED", code(expect(ann.get(CATEGORIES), 403)));
    }

    // ---- settings ----

    @Test
    void workflowSettingsAreEditableAndAiSettingsAreNotPartOfThisPage() throws Exception {
        JsonNode all = expect(root.get(SETTINGS), 200);
        Set<String> keys = new HashSet<>();
        for (JsonNode s : all) {
            keys.add(s.path("key").asString());
        }
        assertTrue(keys.contains("workflow.reopen_window_days"));
        assertTrue(keys.stream().noneMatch(k -> k.startsWith("ai.")), "AI settings have their own page");

        JsonNode updated = expect(root.putJson(SETTINGS + "/{key}", Map.of("value", "14"), "workflow.reopen_window_days"), 200);
        assertEquals("14", updated.path("value").asString());
        assertEquals(1, auditCount("SETTING_CHANGED"));
        assertEquals("VALIDATION_FAILED", code(expect(
                root.putJson(SETTINGS + "/{key}", Map.of("value", "abc"), "workflow.reopen_window_days"), 400)));
        assertEquals("NOT_FOUND", code(expect(root.putJson(SETTINGS + "/{key}", Map.of("value", "false"), "ai.enabled"), 404)));
        assertEquals("NOT_FOUND", code(expect(root.putJson(SETTINGS + "/{key}", Map.of("value", "1"), "no.such.key"), 404)));
        assertEquals("ACCESS_DENIED", code(expect(
                ann.putJson(SETTINGS + "/{key}", Map.of("value", "3"), "workflow.reopen_window_days"), 403)));
    }

    // ---- audit ----

    @Test
    void theAuditTrailIsSearchableByAdministratorsAndExportableOnlyByTheAuditor() throws Exception {
        expect(root.postJson(TEAMS, Map.of("name", "Audit Subject")), 201);

        JsonNode found = expect(root.get(AUDIT + "?action=team_created"), 200);
        assertEquals(1, found.path("totalElements").asInt());
        assertEquals("root@example.com", found.path("content").path(0).path("actor").path("email").asString());
        assertEquals("VALIDATION_FAILED", code(expect(root.get(AUDIT + "?action=a;b"), 400)));
        assertEquals("VALIDATION_FAILED", code(expect(root.get(AUDIT + "?from=2026-05-02&to=2026-05-01"), 400)));
        assertEquals("ACCESS_DENIED", code(expect(eve.get(AUDIT), 403)));
        expect(audrey.get(AUDIT), 200);

        // separation of duties: administrators cannot export, the auditor can
        assertEquals("ACCESS_DENIED", code(expect(root.get(AUDIT + "/export.csv"), 403)));
        assertEquals("ACCESS_DENIED", code(expect(eve.get(AUDIT + "/export.csv"), 403)));

        ResultActions download = audrey.get(AUDIT + "/export.csv");
        download.andExpect(status().isOk());
        MvcResult result = download.andReturn();
        assertTrue(result.getResponse().getContentType().startsWith("text/csv"));
        assertTrue(result.getResponse().getHeader("Content-Disposition").contains("audit-events-"));
        String csv = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("﻿occurredAt,actorName,actorEmail,action,"));
        assertTrue(csv.contains("TEAM_CREATED"));

        // the export itself is on record, with the number of rows it contained
        JsonNode exported = expect(audrey.get(AUDIT + "?action=AUDIT_EXPORTED"), 200);
        assertEquals(1, exported.path("totalElements").asInt());
        assertEquals("audrey@example.com", exported.path("content").path(0).path("actor").path("email").asString());
        assertTrue(Integer.parseInt(exported.path("content").path(0).path("details").path("rows").asString()) >= 1);

        assertEquals("VALIDATION_FAILED", code(expect(
                audrey.get(AUDIT + "/export.csv?from=2024-01-01&to=2026-01-01"), 400)));
    }

    // ---- system ----

    @Test
    void theSystemStatusReportsTheRealStateOfTheInstallation() throws Exception {
        JsonNode status = expect(root.get("/api/v1/admin/system/status"), 200);
        assertEquals("UP", status.path("database").path("status").asString());
        assertEquals("LOG_ONLY", status.path("email").path("mode").asString());
        assertEquals("LOCAL", status.path("storage").path("mode").asString());
        assertEquals("UNAVAILABLE", status.path("ai").path("state").asString());
        assertNotNull(status.path("checkedAt").asString());
        assertEquals("ACCESS_DENIED", code(expect(ann.get("/api/v1/admin/system/status"), 403)));
        assertEquals("ACCESS_DENIED", code(expect(audrey.get("/api/v1/admin/system/status"), 403)));
    }
}
