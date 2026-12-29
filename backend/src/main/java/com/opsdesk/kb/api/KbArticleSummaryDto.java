package com.opsdesk.kb.api;

import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.UserRef;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A knowledge-base article without its body. Mirrors {@code KbArticleSummary} in api.models.ts.
 *
 * @param excerpt plain-text search-hit excerpt, null when the list did not come from a search
 * @param rank    relevance score from search or recommendation, null otherwise
 */
public record KbArticleSummaryDto(
        UUID id,
        String title,
        String summary,
        String excerpt,
        CategoryRef category,
        List<String> tags,
        KbStatus status,
        KbAudience audience,
        UserRef author,
        Instant createdAt,
        Instant updatedAt,
        Instant publishedAt,
        int helpfulCount,
        int notHelpfulCount,
        Double rank) {}
