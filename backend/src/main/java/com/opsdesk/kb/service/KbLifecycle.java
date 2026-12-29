package com.opsdesk.kb.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.kb.api.KbStatus;
import java.util.UUID;

/**
 * The life of an article and who may move it along.
 *
 * <pre>
 *   DRAFT ──publish──▶ PUBLISHED ──archive──▶ ARCHIVED
 *     ▲  ◀──unpublish──┘   │                    │
 *     │                    └──archive──▶ ARCHIVED ─publish─▶ PUBLISHED
 *     └─────────────────unpublish───────────────┘
 * </pre>
 *
 * A new article is always a draft. An archived article cannot be edited; publish or unpublish it first. Editing a
 * published article changes what readers see at once (every edit keeps a revision).
 */
public final class KbLifecycle {

    public enum Action { PUBLISH, UNPUBLISH, ARCHIVE }

    private KbLifecycle() {}

    /** @return the status after the action, or throws when the action does not apply to the current status */
    public static KbStatus apply(KbStatus current, Action action) {
        return switch (action) {
            case PUBLISH -> {
                if (current == KbStatus.PUBLISHED) {
                    throw ApiException.invalidTransition("The article is already published.");
                }
                yield KbStatus.PUBLISHED;
            }
            case UNPUBLISH -> {
                if (current == KbStatus.DRAFT) {
                    throw ApiException.invalidTransition("The article is not published.");
                }
                yield KbStatus.DRAFT;
            }
            case ARCHIVE -> {
                if (current == KbStatus.ARCHIVED) {
                    throw ApiException.invalidTransition("The article is already archived.");
                }
                yield KbStatus.ARCHIVED;
            }
        };
    }

    private static boolean isAuthor(KbViewer viewer, UUID authorId) {
        return viewer.edit() && viewer.id().equals(authorId);
    }

    /** Publishers edit any article that is not archived; authors edit their own drafts and published articles. */
    public static boolean canEdit(KbViewer viewer, KbStatus status, UUID authorId) {
        return status != KbStatus.ARCHIVED && (viewer.publish() || isAuthor(viewer, authorId));
    }

    /** Publishing and unpublishing (and with it the audience of a published article) is for publishers. */
    public static boolean canPublish(KbViewer viewer) {
        return viewer.publish();
    }

    public static boolean canArchive(KbViewer viewer, KbStatus status, UUID authorId) {
        return status != KbStatus.ARCHIVED && (viewer.publish() || isAuthor(viewer, authorId));
    }

    /** Authors delete their own drafts; published or archived articles are deleted by publishers only. */
    public static boolean canDelete(KbViewer viewer, KbStatus status, UUID authorId) {
        return viewer.publish() || (isAuthor(viewer, authorId) && status == KbStatus.DRAFT);
    }

    /** The revision history (older texts) is for the author and for publishers. */
    public static boolean canSeeHistory(KbViewer viewer, UUID authorId) {
        return viewer.publish() || isAuthor(viewer, authorId);
    }

    /** Switching a published article between staff-only and everybody exposes or hides it at once: publishers only. */
    public static boolean mayChangeAudience(KbViewer viewer, KbStatus status) {
        return status != KbStatus.PUBLISHED || viewer.publish();
    }
}
