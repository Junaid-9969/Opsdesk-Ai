package com.opsdesk.kb.api;

import com.opsdesk.security.AppUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What the AI module needs from the knowledge base. Implemented by the knowledge-base module; every method applies
 * the same visibility rules as the KB API (only PUBLISHED articles; STAFF-audience articles only for staff).
 */
public interface KbSearchPort {

    /**
     * Published articles related to free text (a ticket title and description), most relevant first, using PostgreSQL
     * full-text search with an OR query ranked by {@code ts_rank}. Returns an empty list when nothing matches or the
     * text has no usable words. This is the retrieval step of AI recommendations and also the complete non-AI fallback.
     */
    List<KbArticleSummaryDto> findRelevant(String text, AppUser viewer, int limit);

    /** A published article the viewer may read, with its text, for grounding a suggested reply. */
    Optional<KbArticleText> articleText(UUID articleId, AppUser viewer);
}
