package com.opsdesk.ai.service;

import com.opsdesk.ai.dto.RecurringInsightsDto;
import com.opsdesk.analytics.api.InsightStats;
import com.opsdesk.analytics.api.InsightsStatsProvider;
import com.opsdesk.security.AppUser;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recurring-problem insights. The statistics are plain database facts and are always returned; the AI interpretation
 * is only attached when a provider can write it, which is not the case while none is connected.
 */
@Service
@Transactional(readOnly = true)
public class RecurringInsightsService {

    static final int DEFAULT_DAYS = 30;

    private final InsightsStatsProvider stats;

    public RecurringInsightsService(InsightsStatsProvider stats) {
        this.stats = stats;
    }

    public RecurringInsightsDto insights(AppUser viewer, UUID teamId, Integer days) {
        InsightStats facts = stats.compute(viewer, teamId, days == null ? DEFAULT_DAYS : days);
        return new RecurringInsightsDto(facts.periodDays(),
                new RecurringInsightsDto.Statistics(facts.totalTickets(), facts.topCategories(), facts.topKeywords()),
                facts.kbGaps().stream()
                        .map(gap -> new RecurringInsightsDto.KbGap(gap.category(), gap.keyword(), gap.ticketCount()))
                        .toList(),
                null, false);
    }
}
