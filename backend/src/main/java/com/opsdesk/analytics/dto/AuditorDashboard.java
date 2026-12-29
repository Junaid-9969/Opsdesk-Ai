package com.opsdesk.analytics.dto;

import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.audit.AuditEventDto;
import java.util.List;

/** Counts and audit events only: no ticket titles, no ticket content, no personal data beyond the audit trail itself. */
public record AuditorDashboard(
        long eventsLast24h,
        long eventsLast7d,
        long adminChangesLast30d,
        long permissionChangesLast30d,
        long slaBreachesLast30d,
        List<LabelCount> actionBreakdown,
        List<AuditEventDto> recentEvents) {}
