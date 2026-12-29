package com.opsdesk.ai;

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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * The AI endpoints in the honest "no provider connected" mode: status and switches work, keyword-based knowledge-base
 * suggestions work, and everything that needs a language model answers 503 AI_UNAVAILABLE. Needs Docker.
 */
class AiApiIT extends AbstractIntegrationTest {

    private static final String AI = "/api/v1/ai";
    private static final String CONFIG = "/api/v1/admin/ai/config";

    private ApiClient eve;
    private ApiClient ann;
    private ApiClient lea;
    private ApiClient root;

    @BeforeEach
    void people() throws Exception {
        data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        UUID annId = data.user("ann@example.com", "Ann Agent", Role.AGENT);
        UUID leaId = data.user("lea@example.com", "Lea Lead", Role.TEAM_LEAD);
        data.user("root@example.com", "Rita Root", Role.ADMIN);
        data.member(TestData.DEFAULT_TEAM_ID, annId, TeamRole.MEMBER);
        data.member(TestData.DEFAULT_TEAM_ID, leaId, TeamRole.LEAD);
        eve = loginAs("eve@example.com");
        ann = loginAs("ann@example.com");
        lea = loginAs("lea@example.com");
        root = loginAs("root@example.com");
    }

    private JsonNode expect(ResultActions actions, int expectedStatus) throws Exception {
        actions.andExpect(status().is(expectedStatus));
        String content = actions.andReturn().getResponse().getContentAsString();
        return content == null || content.isEmpty() ? null : json.readTree(content);
    }

    @Test
    void theStatusIsHonestForEveryone() throws Exception {
        assertEquals(401, anonymous().get(AI + "/status").andReturn().getResponse().getStatus());
        JsonNode status = expect(eve.get(AI + "/status"), 200);
        assertEquals("UNAVAILABLE", status.path("state").asString());
        assertTrue(status.path("message").asString().contains("No AI provider"));
        assertTrue(status.path("provider").isNull());
        for (JsonNode feature : status.path("features")) {
            assertFalse(feature.asBoolean());
        }
        assertEquals(0, status.path("limits").path("usedToday").asInt());
    }

    @Test
    void generativeEndpointsAnswerServiceUnavailableForPermittedUsers() throws Exception {
        String id = UUID.randomUUID().toString();
        assertEquals("AI_UNAVAILABLE", expect(ann.postJson(AI + "/triage", Map.of("title", "VPN")), 503).path("code").asString());
        assertEquals("AI_UNAVAILABLE", expect(ann.post(AI + "/tickets/{id}/summary", id), 503).path("code").asString());
        assertEquals("AI_UNAVAILABLE", expect(ann.postJson(AI + "/tickets/{id}/suggest-reply", Map.of(), id), 503).path("code").asString());
        assertEquals("AI_UNAVAILABLE", expect(ann.postJson(AI + "/search/interpret", Map.of("query", "open tickets"), id), 503).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(eve.postJson(AI + "/triage", Map.of("title", "VPN")), 403).path("code").asString());
    }

    @Test
    void knowledgeBaseSuggestionsWorkWithoutAi() throws Exception {
        Map<String, Object> article = new LinkedHashMap<>();
        article.put("title", "Fix VPN disconnects every hour");
        article.put("summary", "Steps to stop the VPN client from dropping.");
        article.put("content", "## Cause\nThe VPN client renews its lease every hour.\n\n## Fix\nUpdate the client to the latest version.");
        article.put("audience", "ALL");
        JsonNode created = expect(ann.postJson("/api/v1/kb/articles", article), 201);
        expect(lea.post("/api/v1/kb/articles/{id}/publish", created.path("id").asString()), 200);

        JsonNode found = expect(eve.postJson(AI + "/kb-recommendations",
                Map.of("title", "VPN keeps dropping", "description", "My VPN disconnects about every hour.")), 200);
        assertFalse(found.path("aiAssisted").asBoolean());
        assertEquals(1, found.path("recommendations").size());
        assertEquals("Fix VPN disconnects every hour", found.path("recommendations").get(0).path("article").path("title").asString());
        assertTrue(found.path("recommendations").get(0).path("relevanceNote").isNull());

        assertEquals("VALIDATION_FAILED", expect(eve.postJson(AI + "/kb-recommendations", Map.of("title", "  ")), 400).path("code").asString());
        assertEquals("NOT_FOUND", expect(eve.postJson(AI + "/kb-recommendations", Map.of("ticketId", UUID.randomUUID().toString())), 404).path("code").asString());
    }

    @Test
    void insightsAreStatisticsOnlyAndLimitedToLeadsAndAdmins() throws Exception {
        assertEquals("ACCESS_DENIED", expect(eve.get(AI + "/insights/recurring"), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(ann.get(AI + "/insights/recurring"), 403).path("code").asString());
        JsonNode insights = expect(lea.get(AI + "/insights/recurring"), 200);
        assertFalse(insights.path("aiAvailable").asBoolean());
        assertTrue(insights.path("interpretation").isNull());
        assertEquals(30, insights.path("periodDays").asInt());
        assertEquals("VALIDATION_FAILED", expect(lea.get(AI + "/insights/recurring?days=2"), 400).path("code").asString());
    }

    @Test
    void onlyAdministratorsChangeTheSwitchesAndTheChangeTakesEffect() throws Exception {
        assertEquals("ACCESS_DENIED", expect(lea.get(CONFIG), 403).path("code").asString());
        JsonNode config = expect(root.get(CONFIG), 200);
        assertTrue(config.path("enabled").asBoolean());
        assertFalse(config.path("providerConfigured").asBoolean());

        Map<String, Object> features = new LinkedHashMap<>();
        for (String name : new String[] {"TRIAGE", "KB_RECOMMENDATIONS", "SUMMARY", "SUGGEST_REPLY", "NL_SEARCH", "INSIGHTS"}) {
            features.put(name, true);
        }
        Map<String, Object> update = new LinkedHashMap<>();
        update.put("enabled", false);
        update.put("model", null);
        update.put("features", features);
        update.put("perUserPerMinute", 5);
        update.put("perUserPerDay", 40);
        JsonNode saved = expect(root.putJson(CONFIG, update), 200);
        assertFalse(saved.path("enabled").asBoolean());
        assertEquals(40, saved.path("perUserPerDay").asInt());
        assertEquals("DISABLED", expect(eve.get(AI + "/status"), 200).path("state").asString());

        update.put("perUserPerMinute", 0);
        assertEquals("VALIDATION_FAILED", expect(root.putJson(CONFIG, update), 400).path("code").asString());
    }
}
