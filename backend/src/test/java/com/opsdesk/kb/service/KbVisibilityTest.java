package com.opsdesk.kb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.api.KbStatus;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class KbVisibilityTest {

    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID SOMEONE_ELSE = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static final KbViewer EMPLOYEE = new KbViewer(ME, false, false, false);
    private static final KbViewer AGENT = new KbViewer(ME, true, true, false);
    private static final KbViewer PUBLISHER = new KbViewer(ME, true, true, true);

    @Test
    void anEmployeeReadsOnlyPublishedArticlesForEverybody() {
        for (KbStatus status : KbStatus.values()) {
            for (KbAudience audience : KbAudience.values()) {
                boolean expected = status == KbStatus.PUBLISHED && audience == KbAudience.ALL;
                assertEquals(expected, KbVisibility.canRead(EMPLOYEE, status, audience, SOMEONE_ELSE),
                        status + "/" + audience);
                assertEquals(expected, KbVisibility.canRead(EMPLOYEE, status, audience, ME),
                        "an employee has no authoring rights: " + status + "/" + audience);
            }
        }
    }

    @Test
    void anAgentAlsoReadsPublishedStaffArticlesAndHisOwnDraftsAndArchive() {
        for (KbStatus status : KbStatus.values()) {
            for (KbAudience audience : KbAudience.values()) {
                assertEquals(status == KbStatus.PUBLISHED, KbVisibility.canRead(AGENT, status, audience, SOMEONE_ELSE),
                        "someone else's " + status + "/" + audience);
                assertTrue(KbVisibility.canRead(AGENT, status, audience, ME), "own " + status + "/" + audience);
            }
        }
    }

    @Test
    void aPublisherReadsEverything() {
        for (KbStatus status : KbStatus.values()) {
            for (KbAudience audience : KbAudience.values()) {
                assertTrue(KbVisibility.canRead(PUBLISHER, status, audience, SOMEONE_ELSE));
            }
        }
    }

    @Test
    void aStaffViewerWithoutEditRightsOnlyReadsPublishedArticles() {
        KbViewer readOnlyStaff = new KbViewer(ME, true, false, false);
        assertTrue(KbVisibility.canRead(readOnlyStaff, KbStatus.PUBLISHED, KbAudience.STAFF, SOMEONE_ELSE));
        assertFalse(KbVisibility.canRead(readOnlyStaff, KbStatus.DRAFT, KbAudience.STAFF, ME));
    }

    @Test
    void theSqlFilterForEmployeesNamesNoParameter() {
        KbVisibility.Filter filter = KbVisibility.filter(EMPLOYEE, "a");
        assertEquals("(a.status = 'PUBLISHED' AND a.audience = 'ALL')", filter.sql());
        assertTrue(filter.params().isEmpty());
    }

    @Test
    void theSqlFilterForAgentsAddsTheStaffAudienceAndTheirOwnArticles() {
        KbVisibility.Filter filter = KbVisibility.filter(AGENT, "ka");
        assertEquals("((ka.status = 'PUBLISHED') OR ka.author_id = :kbViewer)", filter.sql());
        assertEquals(Map.of(KbVisibility.VIEWER_PARAM, ME), filter.params());
    }

    @Test
    void theSqlFilterForPublishersIsAlwaysTrue() {
        KbVisibility.Filter filter = KbVisibility.filter(PUBLISHER, "a");
        assertEquals("TRUE", filter.sql());
        assertTrue(filter.params().isEmpty());
    }

    @Test
    void theSqlFilterForReadOnlyStaffHasNoParameter() {
        KbVisibility.Filter filter = KbVisibility.filter(new KbViewer(ME, true, false, false), "a");
        assertEquals("(a.status = 'PUBLISHED')", filter.sql());
        assertTrue(filter.params().isEmpty());
    }

    @Test
    void recommendationsNeverUseDraftsEvenForThePublisher() {
        assertEquals("(a.status = 'PUBLISHED' AND a.audience = 'ALL')", KbVisibility.publishedFilter(EMPLOYEE, "a"));
        assertEquals("(a.status = 'PUBLISHED')", KbVisibility.publishedFilter(AGENT, "a"));
        assertEquals("(a.status = 'PUBLISHED')", KbVisibility.publishedFilter(PUBLISHER, "a"));
    }
}
