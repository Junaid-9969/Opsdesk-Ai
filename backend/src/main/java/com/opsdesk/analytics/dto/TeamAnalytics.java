package com.opsdesk.analytics.dto;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.common.ref.TeamRef;
import java.util.List;

/** {@code team} is null for organisation-wide figures (administrators only). */
public record TeamAnalytics(
        TeamRef team,
        List<TeamRef> availableTeams,
        int periodDays,
        long backlog,
        long open,
        long unassigned,
        long overdue,
        long atRisk,
        long createdInPeriod,
        long resolvedInPeriod,
        Double slaCompliancePercent,
        Double avgFirstResponseMinutes,
        Double avgResolutionMinutes,
        List<OpenResolvedPoint> openVsResolved,
        List<SlaTrendPoint> slaTrend,
        List<AgentWorkload> workloadByAgent,
        List<LabelCount> volumeByCategory,
        List<LabelCount> volumeByPriority,
        List<LabelCount> statusDistribution,
        List<LabelCount> recurringKeywords) {}
