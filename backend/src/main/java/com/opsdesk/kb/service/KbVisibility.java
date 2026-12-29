package com.opsdesk.kb.service;

import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.api.KbStatus;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who may read which article. One rule, written twice on purpose and tested against each other: {@link #canRead} for a
 * single article and {@link #filter} as the SQL condition of lists and searches.
 *
 * <ul>
 *   <li>Everybody who may use the knowledge base reads <b>published</b> articles for the audience {@code ALL}.
 *   <li>Support staff ({@code KB_VIEW_STAFF}) also read published articles for the audience {@code STAFF}.
 *   <li>An author with {@code KB_EDIT} also sees their own drafts and archived articles.
 *   <li>A publisher ({@code KB_PUBLISH}) sees everything.
 * </ul>
 *
 * An article the viewer may not read does not exist for them: callers answer 404, never 403.
 */
public final class KbVisibility {

    /** The name of the SQL parameter that carries the viewer's id. */
    public static final String VIEWER_PARAM = "kbViewer";

    private KbVisibility() {}

    public static boolean canRead(KbViewer viewer, KbStatus status, KbAudience audience, UUID authorId) {
        if (viewer.publish()) {
            return true;
        }
        if (viewer.edit() && viewer.id().equals(authorId)) {
            return true;
        }
        return status == KbStatus.PUBLISHED && (audience == KbAudience.ALL || viewer.viewStaff());
    }

    /** A condition for the articles table, and the parameters it uses (empty or one entry). */
    public record Filter(String sql, Map<String, Object> params) {}

    /** @param alias the alias of {@code knowledge_articles} in the query */
    public static Filter filter(KbViewer viewer, String alias) {
        if (viewer.publish()) {
            return new Filter("TRUE", Map.of());
        }
        String published = viewer.viewStaff()
                ? "(" + alias + ".status = 'PUBLISHED')"
                : "(" + alias + ".status = 'PUBLISHED' AND " + alias + ".audience = 'ALL')";
        if (!viewer.edit()) {
            return new Filter(published, Map.of());
        }
        Map<String, Object> params = new HashMap<>();
        params.put(VIEWER_PARAM, viewer.id());
        return new Filter("(" + published + " OR " + alias + ".author_id = :" + VIEWER_PARAM + ")", params);
    }

    /**
     * Only published articles, as the recommendation and reply-suggestion features may use them: no drafts, not even the
     * viewer's own, and staff-only articles for staff only.
     */
    public static String publishedFilter(KbViewer viewer, String alias) {
        return viewer.viewStaff()
                ? "(" + alias + ".status = 'PUBLISHED')"
                : "(" + alias + ".status = 'PUBLISHED' AND " + alias + ".audience = 'ALL')";
    }
}
