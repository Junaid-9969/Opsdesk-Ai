package com.opsdesk.kb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.kb.api.KbStatus;
import com.opsdesk.kb.service.KbLifecycle.Action;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class KbLifecycleTest {

    private static final UUID ME = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID SOMEONE_ELSE = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static final KbViewer EMPLOYEE = new KbViewer(ME, false, false, false);
    private static final KbViewer AGENT = new KbViewer(ME, true, true, false);
    private static final KbViewer PUBLISHER = new KbViewer(ME, true, true, true);

    private static void rejected(KbStatus from, Action action) {
        ApiException error = assertThrows(ApiException.class, () -> KbLifecycle.apply(from, action), from + " " + action);
        assertEquals(ErrorCode.INVALID_STATE_TRANSITION, error.code());
    }

    @Test
    void publishingMovesDraftsAndArchivedArticlesToPublished() {
        assertEquals(KbStatus.PUBLISHED, KbLifecycle.apply(KbStatus.DRAFT, Action.PUBLISH));
        assertEquals(KbStatus.PUBLISHED, KbLifecycle.apply(KbStatus.ARCHIVED, Action.PUBLISH));
        rejected(KbStatus.PUBLISHED, Action.PUBLISH);
    }

    @Test
    void unpublishingMovesPublishedAndArchivedArticlesBackToDraft() {
        assertEquals(KbStatus.DRAFT, KbLifecycle.apply(KbStatus.PUBLISHED, Action.UNPUBLISH));
        assertEquals(KbStatus.DRAFT, KbLifecycle.apply(KbStatus.ARCHIVED, Action.UNPUBLISH));
        rejected(KbStatus.DRAFT, Action.UNPUBLISH);
    }

    @Test
    void archivingMovesDraftsAndPublishedArticlesToArchived() {
        assertEquals(KbStatus.ARCHIVED, KbLifecycle.apply(KbStatus.DRAFT, Action.ARCHIVE));
        assertEquals(KbStatus.ARCHIVED, KbLifecycle.apply(KbStatus.PUBLISHED, Action.ARCHIVE));
        rejected(KbStatus.ARCHIVED, Action.ARCHIVE);
    }

    @Test
    void publishersEditAnyArticleThatIsNotArchived() {
        assertTrue(KbLifecycle.canEdit(PUBLISHER, KbStatus.DRAFT, SOMEONE_ELSE));
        assertTrue(KbLifecycle.canEdit(PUBLISHER, KbStatus.PUBLISHED, SOMEONE_ELSE));
        assertFalse(KbLifecycle.canEdit(PUBLISHER, KbStatus.ARCHIVED, SOMEONE_ELSE));
    }

    @Test
    void authorsEditTheirOwnDraftsAndPublishedArticlesButNotOthers() {
        assertTrue(KbLifecycle.canEdit(AGENT, KbStatus.DRAFT, ME));
        assertTrue(KbLifecycle.canEdit(AGENT, KbStatus.PUBLISHED, ME));
        assertFalse(KbLifecycle.canEdit(AGENT, KbStatus.ARCHIVED, ME));
        assertFalse(KbLifecycle.canEdit(AGENT, KbStatus.DRAFT, SOMEONE_ELSE));
        assertFalse(KbLifecycle.canEdit(AGENT, KbStatus.PUBLISHED, SOMEONE_ELSE));
    }

    @Test
    void employeesNeverEdit() {
        for (KbStatus status : KbStatus.values()) {
            assertFalse(KbLifecycle.canEdit(EMPLOYEE, status, ME));
            assertFalse(KbLifecycle.canArchive(EMPLOYEE, status, ME));
            assertFalse(KbLifecycle.canDelete(EMPLOYEE, status, ME));
        }
        assertFalse(KbLifecycle.canPublish(EMPLOYEE));
    }

    @Test
    void onlyPublishersPublish() {
        assertTrue(KbLifecycle.canPublish(PUBLISHER));
        assertFalse(KbLifecycle.canPublish(AGENT));
    }

    @Test
    void authorsArchiveTheirOwnArticlesAndPublishersAnyArticle() {
        assertTrue(KbLifecycle.canArchive(AGENT, KbStatus.PUBLISHED, ME));
        assertFalse(KbLifecycle.canArchive(AGENT, KbStatus.PUBLISHED, SOMEONE_ELSE));
        assertFalse(KbLifecycle.canArchive(AGENT, KbStatus.ARCHIVED, ME));
        assertTrue(KbLifecycle.canArchive(PUBLISHER, KbStatus.DRAFT, SOMEONE_ELSE));
        assertFalse(KbLifecycle.canArchive(PUBLISHER, KbStatus.ARCHIVED, SOMEONE_ELSE));
    }

    @Test
    void authorsDeleteOnlyTheirOwnDraftsPublishersAnything() {
        assertTrue(KbLifecycle.canDelete(AGENT, KbStatus.DRAFT, ME));
        assertFalse(KbLifecycle.canDelete(AGENT, KbStatus.PUBLISHED, ME));
        assertFalse(KbLifecycle.canDelete(AGENT, KbStatus.ARCHIVED, ME));
        assertFalse(KbLifecycle.canDelete(AGENT, KbStatus.DRAFT, SOMEONE_ELSE));
        for (KbStatus status : KbStatus.values()) {
            assertTrue(KbLifecycle.canDelete(PUBLISHER, status, SOMEONE_ELSE));
        }
    }

    @Test
    void theAudienceOfAPublishedArticleChangesOnlyThroughAPublisher() {
        assertTrue(KbLifecycle.mayChangeAudience(AGENT, KbStatus.DRAFT));
        assertTrue(KbLifecycle.mayChangeAudience(AGENT, KbStatus.ARCHIVED));
        assertFalse(KbLifecycle.mayChangeAudience(AGENT, KbStatus.PUBLISHED));
        assertTrue(KbLifecycle.mayChangeAudience(PUBLISHER, KbStatus.PUBLISHED));
    }
}
