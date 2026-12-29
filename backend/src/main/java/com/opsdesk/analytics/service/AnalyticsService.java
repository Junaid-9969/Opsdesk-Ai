package com.opsdesk.analytics.service;

import com.opsdesk.admin.api.SystemStatusProvider;
import com.opsdesk.analytics.api.LabelCount;
import com.opsdesk.analytics.dto.ActivityItem;
import com.opsdesk.analytics.dto.AdminDashboard;
import com.opsdesk.analytics.dto.AgentDashboard;
import com.opsdesk.analytics.dto.AuditorDashboard;
import com.opsdesk.analytics.dto.EmployeeDashboard;
import com.opsdesk.analytics.dto.TeamAnalytics;
import com.opsdesk.analytics.service.AnalyticsScope.Scope;
import com.opsdesk.analytics.service.TicketMetrics.Headline;
import com.opsdesk.analytics.service.TicketMetrics.SlaOutcome;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.ref.TeamRef;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.tickets.api.TicketSummaryDto;
import com.opsdesk.tickets.api.TicketSummaryProvider;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Assembles the dashboard of each role. The controller checks the coarse permission; every method here checks it again
 * and narrows the data to what the viewer may see ({@link AnalyticsScope}), so a mistake in one place cannot widen
 * access. Figures come from {@link TicketMetrics}; ticket summaries are assembled by the tickets module so that the
 * same visibility rules apply as on the ticket list.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    static final int RECENT_TICKETS = 5;
    static final int RECENT_ACTIVITY = 10;
    static final int ATTENTION_QUEUE = 10;
    static final int WORKLOAD_ROWS = 50;
    static final int PERFORMANCE_ROWS = 20;
    static final int CATEGORY_ROWS = 10;
    static final int KEYWORD_ROWS = 10;
    static final int RECENT_AUDIT_EVENTS = 10;
    static final int ACTION_BREAKDOWN_ROWS = 12;

    /** The employee and agent dashboards always speak of "the last 30 days". */
    private static final int PERSONAL_DAYS = 30;

    private final TicketMetrics metrics;
    private final AuditMetrics auditMetrics;
    private final TicketSummaryProvider summaries;
    private final AuditService audit;
    private final SystemStatusProvider systemStatus;
    private final Clock clock;

    public AnalyticsService(TicketMetrics metrics, AuditMetrics auditMetrics, TicketSummaryProvider summaries,
                            AuditService audit, SystemStatusProvider systemStatus, Clock clock) {
        this.metrics = metrics;
        this.auditMetrics = auditMetrics;
        this.summaries = summaries;
        this.audit = audit;
        this.systemStatus = systemStatus;
        this.clock = clock;
    }

    // ---- employee ----------------------------------------------------------------------------

    public EmployeeDashboard employee(AppUser viewer) {
        require(viewer, Permission.ANALYTICS_PERSONAL);
        Scope mine = AnalyticsScope.requestedBy(viewer.getId());
        Period last30 = Period.of(PERSONAL_DAYS, clock.instant());

        long open = metrics.count(mine, null, TicketMetrics.OPEN);
        long waiting = metrics.count(mine, null, "t.status = 'WAITING_FOR_USER'");
        long resolved = metrics.count(mine, last30, TicketMetrics.RESOLVED_IN_PERIOD);
        List<TicketSummaryDto> recent = summaries.byIds(metrics.recentTicketIds(mine, RECENT_TICKETS), viewer);
        List<ActivityItem> activity = metrics.recentActivity(mine, viewer.getId(), RECENT_ACTIVITY);
        return new EmployeeDashboard(open, waiting, resolved, recent, activity);
    }

    // ---- agent -------------------------------------------------------------------------------

    public AgentDashboard agent(AppUser viewer) {
        require(viewer, Permission.TICKET_VIEW_TEAM);
        Scope queue = AnalyticsScope.agent(viewer);
        Scope assigned = AnalyticsScope.assignedTo(viewer.getId());
        Period last30 = Period.of(PERSONAL_DAYS, clock.instant());

        Headline inQueue = metrics.headline(queue, last30);
        long assignedOpen = metrics.count(assigned, null, TicketMetrics.OPEN);
        Headline mine = metrics.headline(assigned, last30);
        SlaOutcome sla = metrics.slaOutcome(assigned, last30);
        AgentDashboard.MyStats stats = new AgentDashboard.MyStats(mine.resolved(),
                metrics.avgFirstResponseMinutes(assigned, last30), metrics.avgResolutionMinutes(assigned, last30),
                sla.percent());

        List<TicketSummaryDto> attention = summaries.byIds(metrics.attentionQueue(queue, ATTENTION_QUEUE), viewer);
        List<LabelCount> workload = metrics.openByStatus(queue);
        List<ActivityItem> activity = metrics.recentActivity(queue, viewer.getId(), RECENT_ACTIVITY);
        return new AgentDashboard(assignedOpen, inQueue.unassigned(), inQueue.highPriorityOpen(), inQueue.atRisk(),
                inQueue.overdue(), workload, stats, attention, activity);
    }

    // ---- team / organisation -----------------------------------------------------------------

    /**
     * @param teamId the team to analyse; null for the whole organisation (administrators) or, for a lead of exactly one
     *               team, that team
     * @param days   length of the reporting period, 7 to 90, default 30
     */
    public TeamAnalytics team(AppUser viewer, UUID teamId, Integer days) {
        UUID resolved = AnalyticsScope.resolveTeam(viewer, teamId, metrics::teamExists);
        Period period = Period.of(days, clock.instant());
        Scope scope = resolved == null ? AnalyticsScope.organisation() : AnalyticsScope.team(resolved);

        Headline h = metrics.headline(scope, period);
        SlaOutcome sla = metrics.slaOutcome(scope, period);
        TeamRef team = resolved == null ? null : metrics.teams(List.of(resolved)).stream().findFirst().orElse(null);
        List<TeamRef> available = viewer.has(Permission.ANALYTICS_ORG) ? metrics.teams(null)
                : metrics.teams(viewer.getLedTeamIds());
        return new TeamAnalytics(team, available, period.days(), h.open(), h.active(), h.unassigned(), h.overdue(),
                h.atRisk(), h.created(), h.resolved(), sla.percent(),
                metrics.avgFirstResponseMinutes(scope, period), metrics.avgResolutionMinutes(scope, period),
                MetricMath.openVsResolved(period.dates(), metrics.createdPerDay(scope, period),
                        metrics.resolvedPerDay(scope, period)),
                MetricMath.slaTrend(period.dates(), metrics.slaMetPerDay(scope, period),
                        metrics.slaBreachedPerDay(scope, period)),
                metrics.workloadByAgent(scope, WORKLOAD_ROWS),
                metrics.createdByCategory(scope, period, CATEGORY_ROWS),
                metrics.createdByPriority(scope, period),
                metrics.createdByStatus(scope, period),
                metrics.keywords(scope, period, KEYWORD_ROWS));
    }

    // ---- administrator -----------------------------------------------------------------------

    public AdminDashboard admin(AppUser viewer, Integer days) {
        require(viewer, Permission.ANALYTICS_ORG);
        Period period = Period.of(days, clock.instant());
        Scope all = AnalyticsScope.organisation();

        Headline h = metrics.headline(all, period);
        SlaOutcome sla = metrics.slaOutcome(all, period);
        return new AdminDashboard(period.days(), h.total(), h.open(), h.created(), h.resolved(), h.overdue(),
                h.unassigned(), metrics.activeUsers(), metrics.activeTeams(), sla.percent(),
                metrics.avgFirstResponseMinutes(all, period), metrics.avgResolutionMinutes(all, period),
                metrics.createdByStatus(all, period),
                metrics.createdByCategory(all, period, CATEGORY_ROWS),
                metrics.createdByPriority(all, period),
                MetricMath.slaTrend(period.dates(), metrics.slaMetPerDay(all, period),
                        metrics.slaBreachedPerDay(all, period)),
                MetricMath.openVsResolved(period.dates(), metrics.createdPerDay(all, period),
                        metrics.resolvedPerDay(all, period)),
                metrics.agentPerformance(all, period, PERFORMANCE_ROWS),
                audit.recent(RECENT_AUDIT_EVENTS),
                systemStatus.current());
    }

    // ---- auditor -----------------------------------------------------------------------------

    public AuditorDashboard auditor(AppUser viewer) {
        require(viewer, Permission.AUDIT_VIEW);
        Instant now = clock.instant();
        AuditMetrics.Counts counts = auditMetrics.counts(now);
        return new AuditorDashboard(counts.last24h(), counts.last7d(), counts.adminChanges30d(),
                counts.permissionChanges30d(), auditMetrics.slaBreaches30d(now),
                auditMetrics.actionBreakdown(now, ACTION_BREAKDOWN_ROWS), audit.recent(RECENT_AUDIT_EVENTS));
    }

    private static void require(AppUser viewer, Permission permission) {
        if (!viewer.has(permission)) {
            throw ApiException.forbidden("You may not view this dashboard.");
        }
    }
}
