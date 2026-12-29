package com.opsdesk.ai.dto;

import com.opsdesk.analytics.api.LabelCount;
import java.time.Instant;
import java.util.List;

/**
 * Recurring-incident insights. {@code statistics} and {@code kbGaps} are database facts; {@code interpretation} is
 * AI-written text about them and is null whenever AI is not available. Mirrors {@code RecurringInsights} in
 * api.models.ts.
 */
public record RecurringInsightsDto(int periodDays, Statistics statistics, List<KbGap> kbGaps,
                                   Interpretation interpretation, boolean aiAvailable) {

    public record Statistics(long totalTickets, List<LabelCount> topCategories, List<LabelCount> topKeywords) {}

    public record KbGap(String category, String keyword, long ticketCount) {}

    public record Interpretation(String text, boolean aiGenerated, Instant generatedAt, String model) {}
}
