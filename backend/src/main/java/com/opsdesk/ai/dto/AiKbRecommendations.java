package com.opsdesk.ai.dto;

import com.opsdesk.kb.api.KbArticleSummaryDto;
import java.util.List;

/**
 * Knowledge-base articles that may solve a problem.
 *
 * @param aiAssisted false when the result is plain full-text retrieval (the case whenever no AI provider is connected)
 * @param notice     tells the reader how the list was produced, or why it is empty
 */
public record AiKbRecommendations(List<KbRecommendation> recommendations, boolean aiAssisted, String notice) {

    /** @param relevanceNote one line on why the article fits; only present when AI wrote it */
    public record KbRecommendation(KbArticleSummaryDto article, String relevanceNote) {}
}
