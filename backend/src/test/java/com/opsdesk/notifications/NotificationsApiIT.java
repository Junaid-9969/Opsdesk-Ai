package com.opsdesk.notifications;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opsdesk.security.Role;
import com.opsdesk.teams.TeamRole;
import com.opsdesk.testsupport.AbstractIntegrationTest;
import com.opsdesk.testsupport.ApiClient;
import com.opsdesk.testsupport.TestData;
import com.opsdesk.tickets.domain.CommentVisibility;
import com.opsdesk.tickets.event.TicketCommentAddedEvent;
import com.opsdesk.tickets.event.TicketRef;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * In-app notifications and their administration, through the real security chain and a real PostgreSQL. Needs Docker;
 * runs with {@code ./mvnw verify}. The WebSocket endpoint is covered by unit tests of its parts (registry, origin policy,
 * frames) and by the end-to-end test of the browser UI, not here.
 */
class NotificationsApiIT extends AbstractIntegrationTest {

    private static final String NOTIFICATIONS = "/api/v1/notifications";
    private static final String SETTINGS = "/api/v1/admin/notification-settings";
    private static final String TICKETS = "/api/v1/tickets";

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID annId;
    private UUID leaId;
    private UUID eveId;
    private ApiClient root;
    private ApiClient ann;
    private ApiClient lea;
    private ApiClient eve;

    @BeforeEach
    void people() throws Exception {
        data.user("root@example.com", "Rita Root", Role.ADMIN);
        annId = data.user("ann@example.com", "Ann Agent", Role.AGENT);
        data.member(TestData.DEFAULT_TEAM_ID, annId, TeamRole.MEMBER);
        leaId = data.user("lea@example.com", "Lea Lead", Role.TEAM_LEAD);
        data.member(TestData.DEFAULT_TEAM_ID, leaId, TeamRole.LEAD);
        eveId = data.user("eve@example.com", "Eve Employee", Role.EMPLOYEE);
        root = loginAs("root@example.com");
        ann = loginAs("ann@example.com");
        lea = loginAs("lea@example.com");
        eve = loginAs("eve@example.com");
    }

    // ---- helpers ----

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

    private JsonNode notifications(ApiClient as) throws Exception {
        return expect(as.get(NOTIFICATIONS), 200);
    }

    private long unread(ApiClient as) throws Exception {
        return expect(as.get(NOTIFICATIONS + "/unread-count"), 200).path("count").asLong();
    }

    private long count(UUID user, String type) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE user_id = :u AND type = :t")
                .param("u", user).param("t", type).query(Long.class).single();
    }

    // ---- creation rules ----

    @Test
    void aNewTicketAlertsTheTeamButNotTheRequester() throws Exception {
        createTicket(eve, "Printer on floor 3 is jammed");

        assertEquals(1, unread(ann));
        assertEquals(1, unread(lea));
        assertEquals(0, unread(eve));
        JsonNode first = notifications(ann).path("content").path(0);
        assertEquals("TICKET_CREATED", first.path("type").asString());
        assertTrue(first.path("title").asString().contains("Printer on floor 3 is jammed"));
        assertTrue(first.path("ticketNumber").asString().startsWith("OPS-"));
        assertEquals(false, first.path("read").asBoolean());
    }

    @Test
    void theConversationNotifiesTheRightPeopleAndNeverLeaksInternalNotes() throws Exception {
        String id = createTicket(eve, "VPN drops every ten minutes");
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        assertEquals(1, count(eveId, "TICKET_ASSIGNED"), "the requester hears that somebody took the ticket");

        expect(ann.postJson(TICKETS + "/{id}/comments", Map.of("body", "Looking into it.", "visibility", "PUBLIC"), id), 201);
        assertEquals(1, count(eveId, "AGENT_RESPONSE"));

        expect(eve.postJson(TICKETS + "/{id}/comments", Map.of("body", "Thank you!", "visibility", "PUBLIC"), id), 201);
        assertEquals(1, count(annId, "COMMENT_ADDED"), "the assignee hears about the requester's reply");

        long beforeNote = unread(eve);
        expect(lea.postJson(TICKETS + "/{id}/comments", Map.of("body", "Check the gateway logs.", "visibility", "INTERNAL"), id), 201);
        assertEquals(2, count(annId, "COMMENT_ADDED"), "the assignee hears about the internal note");
        assertEquals(beforeNote, unread(eve), "the requester never hears about internal notes");
        for (JsonNode n : notifications(eve).path("content")) {
            assertTrue(!n.path("body").asString().contains("gateway"), "no internal content in notifications");
        }
    }

    @Test
    void resolvingATicketTellsTheRequester() throws Exception {
        String id = createTicket(eve, "Shared drive is read-only");
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        expect(ann.postJson(TICKETS + "/{id}/transitions", Map.of("to", "IN_PROGRESS"), id), 200);
        Map<String, Object> resolve = new HashMap<>();
        resolve.put("to", "RESOLVED");
        resolve.put("resolutionSummary", "Permissions were corrected on the share.");
        expect(ann.postJson(TICKETS + "/{id}/transitions", resolve, id), 200);
        assertEquals(1, count(eveId, "TICKET_RESOLVED"));
    }

    // ---- own data ----

    @Test
    void notificationsCanBeReadOneByOneOrAllAtOnceAndOnlyByTheirOwner() throws Exception {
        createTicket(eve, "First problem");
        createTicket(eve, "Second problem");
        assertEquals(2, unread(ann));

        String firstId = notifications(ann).path("content").path(0).path("id").asString();
        expect(ann.post(NOTIFICATIONS + "/{id}/read", firstId), 204);
        assertEquals(1, unread(ann));
        expect(ann.post(NOTIFICATIONS + "/{id}/read", firstId), 204); // reading twice is fine

        // somebody else's notification is "not found", exactly like one that does not exist
        assertEquals("NOT_FOUND", expect(lea.post(NOTIFICATIONS + "/{id}/read", firstId), 404).path("code").asString());
        expect(lea.post(NOTIFICATIONS + "/{id}/read", UUID.randomUUID()), 404);
        assertEquals(2, unread(lea), "nothing of theirs changed");

        expect(ann.post(NOTIFICATIONS + "/read-all"), 204);
        expect(ann.post(NOTIFICATIONS + "/read-all"), 204);
        assertEquals(0, unread(ann));
        assertEquals(2, notifications(ann).path("totalElements").asLong(), "read notifications stay in the list");
        assertEquals(0, expect(ann.get(NOTIFICATIONS + "?unreadOnly=true"), 200).path("content").size());
    }

    @Test
    void theListIsNewestFirstAndPaged() throws Exception {
        createTicket(eve, "Oldest");
        createTicket(eve, "Middle");
        createTicket(eve, "Newest");

        JsonNode page0 = expect(ann.get(NOTIFICATIONS + "?size=2&page=0"), 200);
        assertEquals(3, page0.path("totalElements").asLong());
        assertEquals(2, page0.path("totalPages").asInt());
        assertEquals(2, page0.path("content").size());
        assertTrue(page0.path("content").path(0).path("title").asString().contains("Newest"));
        JsonNode page1 = expect(ann.get(NOTIFICATIONS + "?size=2&page=1"), 200);
        assertEquals(1, page1.path("content").size());
        assertTrue(page1.path("content").path(0).path("title").asString().contains("Oldest"));
        expect(ann.get(NOTIFICATIONS + "?size=1000"), 400);
        expect(anonymous().get(NOTIFICATIONS), 401);
    }

    @Test
    void theSameEventDeliveredTwiceCreatesOneNotification() throws Exception {
        String ticketId = createTicket(eve, "Duplicate delivery");
        TicketRef ref = jdbc.sql("SELECT ticket_number, title FROM tickets WHERE id = CAST(:id AS uuid)")
                .param("id", ticketId)
                .query((rs, n) -> new TicketRef(UUID.fromString(ticketId), rs.getString("ticket_number"), rs.getString("title"),
                        eveId, null, TestData.DEFAULT_TEAM_ID))
                .single();
        TicketCommentAddedEvent event = new TicketCommentAddedEvent(ref, annId, Instant.now(), UUID.randomUUID(),
                CommentVisibility.PUBLIC, false, true);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            events.publishEvent(event);
            events.publishEvent(event);
        });

        assertEquals(1, count(eveId, "AGENT_RESPONSE"));
    }

    // ---- settings ----

    @Test
    void onlyAdministratorsManageNotificationSettings() throws Exception {
        for (ApiClient other : new ApiClient[] {ann, lea, eve}) {
            assertEquals("ACCESS_DENIED", expect(other.get(SETTINGS), 403).path("code").asString());
        }
        JsonNode all = expect(root.get(SETTINGS), 200);
        assertEquals(10, all.size());

        Map<String, Object> off = Map.of("eventType", "TICKET_CREATED", "inAppEnabled", false, "emailEnabled", false);
        expect(ann.putJson(SETTINGS + "/TICKET_CREATED", off), 403);
        JsonNode changed = expect(root.putJson(SETTINGS + "/TICKET_CREATED", off), 200);
        assertEquals(false, changed.path("inAppEnabled").asBoolean());
        assertEquals(1, jdbc.sql("SELECT count(*) FROM audit_events WHERE action = 'NOTIFICATION_SETTINGS_CHANGED'")
                .query(Long.class).single());

        expect(root.putJson(SETTINGS + "/NO_SUCH_TYPE", off), 404);
        expect(root.putJson(SETTINGS + "/COMMENT_ADDED", off), 400); // the body names another type
        expect(root.putJson(SETTINGS + "/COMMENT_ADDED", Map.of("inAppEnabled", true)), 400); // a flag is missing
    }

    @Test
    void aSwitchedOffKindCreatesNoNotificationAtAll() throws Exception {
        Map<String, Object> off = Map.of("eventType", "TICKET_CREATED", "inAppEnabled", false, "emailEnabled", false);
        expect(root.putJson(SETTINGS + "/TICKET_CREATED", off), 200);
        createTicket(eve, "Nobody is told");
        assertEquals(0, unread(ann));
        assertEquals(0, unread(lea));
    }

    // ---- e-mail ----

    @Test
    void withoutAMailServerTheEmailIsRecordedAsLogOnlyNeverAsSent() throws Exception {
        String id = createTicket(eve, "Needs an e-mail");
        expect(ann.post(TICKETS + "/{id}/accept", id), 200);
        expect(ann.postJson(TICKETS + "/{id}/comments", Map.of("body", "We are on it.", "visibility", "PUBLIC"), id), 201);

        // AGENT_RESPONSE has e-mail switched on in the reference data; sending is asynchronous, so wait briefly
        String statusValue = "NONE";
        for (int i = 0; i < 50 && statusValue.equals("NONE"); i++) {
            statusValue = jdbc.sql("SELECT email_status FROM notifications WHERE user_id = :u AND type = 'AGENT_RESPONSE'")
                    .param("u", eveId).query(String.class).single();
            if (statusValue.equals("NONE")) {
                Thread.sleep(100);
            }
        }
        assertEquals("LOG_ONLY", statusValue);
        assertEquals(0, jdbc.sql("SELECT count(*) FROM notifications WHERE email_status = 'SENT'").query(Long.class).single());
        // types without e-mail keep the default
        assertEquals("NONE", jdbc.sql("SELECT email_status FROM notifications WHERE user_id = :u AND type = 'TICKET_CREATED' LIMIT 1")
                .param("u", annId).query(String.class).single());
    }
}
