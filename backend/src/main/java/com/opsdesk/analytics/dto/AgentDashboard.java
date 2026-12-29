package com.opsdesk.analytics.dto;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.tickets.api.TicketSummaryDto;
import java.util.List;

public record AgentDashboard(
        long assignedOpen,
        long unassignedInMyQueues,
        long highPriorityOpen,
        long atRisk,
        long overdue,
        List<LabelCount> workloadByStatus,
        MyStats myStats,
        List<TicketSummaryDto> attentionQueue,
        List<ActivityItem> recentActivity) {

    public record MyStats(long resolvedLast30Days, Double avgFirstResponseMinutes, Double avgResolutionMinutes,
                          Double slaCompliancePercent) {}
}
