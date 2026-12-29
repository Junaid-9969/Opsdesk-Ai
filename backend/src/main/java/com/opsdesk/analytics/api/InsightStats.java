package com.opsdesk.analytics.api;

import java.util.List;

/**
 * Plain database statistics about recurring problems: the factual input of the AI "recurring incident insights"
 * feature, also shown without any AI.
 *
 * @param kbGaps combinations of category and keyword that appear in many recent tickets while no published
 *               knowledge-base article covers the keyword
 */
public record InsightStats(
        int periodDays,
        long totalTickets,
        List<LabelCount> topCategories,
        List<LabelCount> topKeywords,
        List<KbGap> kbGaps) {

    public record KbGap(String category, String keyword, long ticketCount) {}
}
