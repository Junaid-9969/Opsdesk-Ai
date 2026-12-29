package com.opsdesk.analytics.service;

import com.opsdesk.analytics.api.InsightStats;
import com.opsdesk.analytics.api.InsightsStatsProvider;
import com.opsdesk.analytics.service.AnalyticsScope.Scope;
import com.opsdesk.security.AppUser;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The plain database statistics about recurring problems: the factual input of the AI "recurring incident insights"
 * feature, also useful without any AI. Which tickets are counted follows the same scope rules as team analytics.
 */
@Service
@Transactional(readOnly = true)
public class InsightsStatsProviderImpl implements InsightsStatsProvider {

    /** A word must recur in at least this many tickets of one category to count as a knowledge-base gap. */
    static final int GAP_MIN_TICKETS = 3;

    private static final int TOP_CATEGORIES = 5;
    private static final int TOP_KEYWORDS = 10;
    private static final int TOP_GAPS = 5;

    private final TicketMetrics metrics;
    private final Clock clock;

    public InsightsStatsProviderImpl(TicketMetrics metrics, Clock clock) {
        this.metrics = metrics;
        this.clock = clock;
    }

    @Override
    public InsightStats compute(AppUser viewer, UUID teamId, int periodDays) {
        UUID team = AnalyticsScope.resolveTeam(viewer, teamId, metrics::teamExists);
        Period period = Period.of(periodDays, clock.instant());
        Scope scope = team == null ? AnalyticsScope.organisation() : AnalyticsScope.team(team);
        return new InsightStats(period.days(), metrics.headline(scope, period).created(),
                metrics.createdByCategory(scope, period, TOP_CATEGORIES), metrics.keywords(scope, period, TOP_KEYWORDS),
                metrics.kbGaps(scope, period, GAP_MIN_TICKETS, TOP_GAPS));
    }
}
