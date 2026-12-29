package com.opsdesk.analytics.dto;

import com.opsdesk.tickets.api.TicketSummaryDto;
import java.util.List;

public record EmployeeDashboard(
        long openTickets,
        long waitingForResponse,
        long resolvedLast30Days,
        List<TicketSummaryDto> recentTickets,
        List<ActivityItem> recentActivity) {}
