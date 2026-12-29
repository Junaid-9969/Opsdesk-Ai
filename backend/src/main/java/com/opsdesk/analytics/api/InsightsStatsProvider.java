package com.opsdesk.analytics.api;

import com.opsdesk.security.AppUser;
import java.util.UUID;

/** Recurring-problem statistics for the AI insights feature. Implemented by the analytics module. */
public interface InsightsStatsProvider {

    /**
     * @param teamId null for the whole organisation (administrators only); a team id restricts to that team's tickets.
     *               The caller must be allowed to see the requested scope: team leads only their own teams.
     */
    InsightStats compute(AppUser viewer, UUID teamId, int periodDays);
}
