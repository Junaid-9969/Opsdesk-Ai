package com.opsdesk.analytics.dto;

import com.opsdesk.admin.api.SystemStatusDto;
import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.audit.AuditEventDto;
import java.util.List;
import java.util.UUID;

public record AdminDashboard(
        int periodDays,
        long totalTickets,
        long openTickets,
        long createdInPeriod,
        long resolvedInPeriod,
        long overdue,
        long unassigned,
        long activeUsers,
        long teamCount,
        Double slaCompliancePercent,
        Double avgFirstResponseMinutes,
        Double avgResolutionMinutes,
        List<LabelCount> statusDistribution,
        List<LabelCount> categoryDistribution,
        List<LabelCount> priorityDistribution,
        List<SlaTrendPoint> slaTrend,
        List<OpenResolvedPoint> openVsResolved,
        List<AgentPerformance> agentPerformance,
        List<AuditEventDto> recentAuditEvents,
        SystemStatusDto health) {

    public record AgentPerformance(UUID userId, String displayName, long open, long resolvedInPeriod,
                                   Double avgResolutionMinutes) {}
}
