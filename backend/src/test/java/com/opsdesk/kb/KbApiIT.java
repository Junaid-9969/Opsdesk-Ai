package com.opsdesk.kb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.security.Role;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

/**
 * The knowledge base through the real security chain and a real PostgreSQL: who may read, write and publish what, the
 * lifecycle, search, votes and history. Needs Docker; runs with {@code ./mvnw verify}.
 */
class KbApiIT extends AbstractIntegrationTest {

    private static final String ARTICLES = "/api/v1/kb/articles";

    private ApiClient eve;
    private ApiClient ann;
    private ApiClient bob;
    private ApiClient lea;
    private ApiClient audrey;

    @BeforeEach
    void people() throws Exception {
        data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        data.user("ann@example.com", "Ann Agent", Role.AGENT);
        data.user("bob@example.com", "Bob Agent", Role.AGENT);
        data.user("lea@example.com", "Lea Lead", Role.TEAM_LEAD);
        data.user("audrey@example.com", "Audrey Auditor", Role.AUDITOR);
        eve = loginAs("eve@example.com");
        ann = loginAs("ann@example.com");
        bob = loginAs("bob@example.com");
        lea = loginAs("lea@example.com");
        audrey = loginAs("audrey@example.com");
    }

    private JsonNode expect(ResultActions actions, int expectedStatus) throws Exception {
        actions.andExpect(status().is(expectedStatus));
        String content = actions.andReturn().getResponse().getContentAsString();
        return content == null || content.isEmpty() ? null : json.readTree(content);
    }

    private Map<String, Object> article(String title, String audience, Integer baseVersion) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("summary", "A short summary of " + title + ".");
        body.put("content", "## " + title + "\n\nRestart the **VPN** client and sign in again.");
        body.put("tags", List.of("VPN", "Remote Access"));
        body.put("audience", audience);
        if (baseVersion != null) {
            body.put("baseVersion", baseVersion);
        }
        return body;
    }

    private String createDraft(ApiClient as, String title, String audience) throws Exception {
        return expect(as.postJson(ARTICLES, article(title, audience, null)), 201).path("id").asString();
    }

    private String createPublished(ApiClient as, String title, String audience) throws Exception {
        String id = createDraft(as, title, audience);
        expect(lea.post(ARTICLES + "/{id}/publish", id), 200);
        return id;
    }

    @Test
    void everyoneNeedsToBeSignedInAndTheAuditorHasNoKnowledgeBase() throws Exception {
        assertEquals(401, anonymous().get(ARTICLES).andReturn().getResponse().getStatus());
        assertEquals("ACCESS_DENIED", expect(audrey.get(ARTICLES), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(audrey.postJson(ARTICLES, article("Not allowed here", "ALL", null)), 403).path("code").asString());
    }

    @Test
    void anAgentWritesADraftThatOnlyAuthorsAndPublishersSee() throws Exception {
        ResultActions created = ann.postJson(ARTICLES, article("Fix VPN client disconnecting", "ALL", null));
        created.andExpect(status().isCreated());
        assertTrue(created.andReturn().getResponse().getHeader("Location").startsWith("/api/v1/kb/articles/"));
        JsonNode draft = json.readTree(created.andReturn().getResponse().getContentAsString());
        String id = draft.path("id").asString();
        assertEquals("DRAFT", draft.path("status").asString());
        assertEquals(1, draft.path("version").asInt());
        assertEquals("remote-access", draft.path("tags").get(0).asString());
        assertTrue(draft.path("actions").path("canEdit").asBoolean());
        assertFalse(draft.path("actions").path("canPublish").asBoolean());

        assertEquals("NOT_FOUND", expect(eve.get(ARTICLES + "/{id}", id), 404).path("code").asString());
        assertEquals("NOT_FOUND", expect(bob.get(ARTICLES + "/{id}", id), 404).path("code").asString());
        assertEquals(id, expect(ann.get(ARTICLES + "/{id}", id), 200).path("id").asString());
        assertEquals(id, expect(lea.get(ARTICLES + "/{id}", id), 200).path("id").asString());
        assertEquals(0, expect(eve.get(ARTICLES), 200).path("totalElements").asInt());
        assertEquals(1, expect(ann.get(ARTICLES + "?mine=true"), 200).path("totalElements").asInt());
    }

    @Test
    void employeesCannotWriteAndBadInputIsRejectedWithFieldErrors() throws Exception {
        assertEquals("ACCESS_DENIED", expect(eve.postJson(ARTICLES, article("Employees cannot write", "ALL", null)), 403).path("code").asString());
        Map<String, Object> bad = article("abc", "ALL", null);
        JsonNode error = expect(ann.postJson(ARTICLES, bad), 400);
        assertEquals("VALIDATION_FAILED", error.path("code").asString());
        assertEquals("title", error.path("fieldErrors").get(0).path("field").asString());
        bad = article("A valid title", "ALL", null);
        bad.put("audience", null);
        assertEquals("VALIDATION_FAILED", expect(ann.postJson(ARTICLES, bad), 400).path("code").asString());
    }

    @Test
    void onlyPublishersPublishAndThenEmployeesFindTheArticle() throws Exception {
        String id = createDraft(ann, "Fix VPN client disconnecting", "ALL");
        assertEquals("ACCESS_DENIED", expect(ann.post(ARTICLES + "/{id}/publish", id), 403).path("code").asString());
        JsonNode published = expect(lea.post(ARTICLES + "/{id}/publish", id), 200);
        assertEquals("PUBLISHED", published.path("status").asString());
        assertEquals("INVALID_STATE_TRANSITION", expect(lea.post(ARTICLES + "/{id}/publish", id), 422).path("code").asString());

        assertEquals(id, expect(eve.get(ARTICLES + "/{id}", id), 200).path("id").asString());
        JsonNode found = expect(eve.get(ARTICLES + "?q=vpn"), 200);
        assertEquals(1, found.path("totalElements").asInt());
        JsonNode hit = found.path("content").get(0);
        assertEquals(id, hit.path("id").asString());
        assertTrue(hit.path("rank").asDouble() > 0);
        assertFalse(hit.path("excerpt").asString().contains("<"));
        assertEquals(0, expect(eve.get(ARTICLES + "?q=printer"), 200).path("totalElements").asInt());
    }

    @Test
    void staffOnlyArticlesStayInvisibleToEmployees() throws Exception {
        String id = createPublished(ann, "Reset the admin token on the gateway", "STAFF");
        assertEquals("NOT_FOUND", expect(eve.get(ARTICLES + "/{id}", id), 404).path("code").asString());
        assertEquals(0, expect(eve.get(ARTICLES + "?q=gateway"), 200).path("totalElements").asInt());
        assertEquals(1, expect(bob.get(ARTICLES + "?q=gateway"), 200).path("totalElements").asInt());
        assertEquals("NOT_FOUND", expect(eve.putJson(ARTICLES + "/{id}/feedback", Map.of("helpful", true), id), 404).path("code").asString());
    }

    @Test
    void editingKeepsRevisionsAndRefusesToOverwriteSomeoneElsesChange() throws Exception {
        String id = createPublished(ann, "Fix VPN client disconnecting", "ALL");
        Map<String, Object> edit = article("Fix VPN client disconnecting", "ALL", 1);
        edit.put("content", "Completely new text about the VPN client.");
        edit.put("changeNote", "Rewritten");
        JsonNode second = expect(ann.putJson(ARTICLES + "/{id}", edit, id), 200);
        assertEquals(2, second.path("version").asInt());
        assertEquals("CONFLICT", expect(ann.putJson(ARTICLES + "/{id}", edit, id), 409).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(bob.putJson(ARTICLES + "/{id}", article("Bob rewrites it", "ALL", 2), id), 403).path("code").asString());

        Map<String, Object> toStaff = article("Fix VPN client disconnecting", "STAFF", 2);
        toStaff.put("content", "Completely new text about the VPN client.");
        assertEquals("ACCESS_DENIED", expect(ann.putJson(ARTICLES + "/{id}", toStaff, id), 403).path("code").asString());

        JsonNode revisions = expect(ann.get(ARTICLES + "/{id}/revisions", id), 200);
        assertEquals(2, revisions.size());
        assertEquals(2, revisions.get(0).path("version").asInt());
        assertEquals("Rewritten", revisions.get(0).path("changeNote").asString());
        assertEquals("ACCESS_DENIED", expect(eve.get(ARTICLES + "/{id}/revisions", id), 403).path("code").asString());
    }

    @Test
    void helpfulVotesCountOncePerPersonAndCanBeWithdrawn() throws Exception {
        String id = createPublished(ann, "Fix VPN client disconnecting", "ALL");
        JsonNode first = expect(eve.putJson(ARTICLES + "/{id}/feedback", Map.of("helpful", true), id), 200);
        assertEquals(1, first.path("helpfulCount").asInt());
        assertEquals("HELPFUL", first.path("myFeedback").asString());
        assertEquals(1, expect(eve.putJson(ARTICLES + "/{id}/feedback", Map.of("helpful", true), id), 200).path("helpfulCount").asInt());
        JsonNode changed = expect(eve.putJson(ARTICLES + "/{id}/feedback", Map.of("helpful", false), id), 200);
        assertEquals(0, changed.path("helpfulCount").asInt());
        assertEquals(1, changed.path("notHelpfulCount").asInt());
        JsonNode withdrawn = expect(eve.delete(ARTICLES + "/{id}/feedback", id), 200);
        assertEquals(0, withdrawn.path("notHelpfulCount").asInt());
        assertEquals("VALIDATION_FAILED", expect(eve.putJson(ARTICLES + "/{id}/feedback", Map.of(), id), 400).path("code").asString());
    }

    @Test
    void archivingUnpublishingAndDeletingFollowTheRules() throws Exception {
        String id = createPublished(ann, "Fix VPN client disconnecting", "ALL");
        assertEquals("ACCESS_DENIED", expect(bob.post(ARTICLES + "/{id}/archive", id), 403).path("code").asString());
        assertEquals("ACCESS_DENIED", expect(ann.delete(ARTICLES + "/{id}", id), 403).path("code").asString());
        assertEquals("DRAFT", expect(lea.post(ARTICLES + "/{id}/unpublish", id), 200).path("status").asString());
        assertEquals("NOT_FOUND", expect(eve.get(ARTICLES + "/{id}", id), 404).path("code").asString());
        assertEquals("ARCHIVED", expect(ann.post(ARTICLES + "/{id}/archive", id), 200).path("status").asString());
        assertEquals("BUSINESS_RULE_VIOLATION", expect(ann.putJson(ARTICLES + "/{id}", article("Edit an archived one", "ALL", null), id), 422).path("code").asString());
        assertEquals(204, lea.delete(ARTICLES + "/{id}", id).andReturn().getResponse().getStatus());
        assertEquals("NOT_FOUND", expect(lea.get(ARTICLES + "/{id}", id), 404).path("code").asString());

        String draft = createDraft(ann, "A draft the author deletes", "ALL");
        assertEquals(204, ann.delete(ARTICLES + "/{id}", draft).andReturn().getResponse().getStatus());
    }

    @Test
    void invalidQueryParametersAreRejected() throws Exception {
        assertEquals("VALIDATION_FAILED", expect(eve.get(ARTICLES + "?sort=password,asc"), 400).path("code").asString());
        assertEquals("VALIDATION_FAILED", expect(eve.get(ARTICLES + "?size=0"), 400).path("code").asString());
        expect(eve.get(ARTICLES + "?status=NOPE"), 400);
        assertEquals(0, expect(eve.get(ARTICLES + "?q=the"), 200).path("totalElements").asInt());
    }
}
