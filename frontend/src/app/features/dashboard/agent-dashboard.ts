import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { AnalyticsApi } from '../../core/api/analytics.api';
import { AuthStore } from '../../core/auth/auth.store';
import { loadedOnce } from '../../core/util/loaded';
import { STATUS_COLORS, statusCounts } from '../../shared/labels';
import { BarListComponent } from '../../shared/charts/bar-list';
import { formatDuration } from '../../shared/pipes';
import { ActivityFeedComponent } from '../../shared/ui/activity-feed';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { StatTileComponent } from '../../shared/ui/stat-tile';
import { TicketRowsComponent } from '../../shared/ui/ticket-rows';

@Component({
  selector: 'od-agent-dashboard',
  imports: [RouterLink, MatButtonModule, PageHeaderComponent, StatTileComponent, TicketRowsComponent, ActivityFeedComponent, BarListComponent, LoadingComponent, ErrorStateComponent, IconComponent],
  template: `
    <div class="od-page od-stack" style="--gap: 20px">
      <od-page-header [title]="'Hello, ' + firstName()" subtitle="Your queue, ordered by what is most urgent.">
        <a mat-flat-button routerLink="/tickets" [queryParams]="{ scope: 'ASSIGNED_TO_ME', open: true }"><od-icon name="inbox" [size]="18" /> My open tickets</a>
        <a mat-stroked-button routerLink="/tickets" [queryParams]="{ scope: 'MY_TEAMS', assignment: 'UNASSIGNED', open: true }">Unassigned queue</a>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="3" [height]="96" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as d) {
        <div class="od-grid" style="--min: 170px">
          <od-stat label="Assigned to me" [value]="d.assignedOpen" icon="assignment_ind" link="/tickets" [query]="{ scope: 'ASSIGNED_TO_ME', open: true }" />
          <od-stat label="Unassigned in my queues" [value]="d.unassignedInMyQueues" icon="inbox" [tone]="d.unassignedInMyQueues > 0 ? 'warning' : 'neutral'" link="/tickets" [query]="{ scope: 'MY_TEAMS', assignment: 'UNASSIGNED', open: true }" />
          <od-stat label="High priority open" [value]="d.highPriorityOpen" icon="priority_high" link="/tickets" [query]="{ scope: 'ALL', open: true, priority: 'HIGH,CRITICAL' }" />
          <od-stat label="At risk" [value]="d.atRisk" icon="warning" [tone]="d.atRisk > 0 ? 'warning' : 'neutral'" link="/tickets" [query]="{ scope: 'ALL', slaState: 'AT_RISK' }" />
          <od-stat label="Overdue" [value]="d.overdue" icon="error" [tone]="d.overdue > 0 ? 'danger' : 'neutral'" link="/tickets" [query]="{ scope: 'ALL', overdue: true }" />
        </div>

        <div class="od-two">
          <section class="od-card" aria-labelledby="attention-h">
            <h2 id="attention-h">Needs your attention</h2>
            <od-ticket-rows [tickets]="d.attentionQueue" [staff]="true" emptyText="Nothing urgent. Your queue is under control." />
          </section>
          <div class="od-stack">
            <section class="od-card" aria-labelledby="work-h">
              <h2 id="work-h">Open work by status</h2>
              <od-bar-list [items]="byStatus()" [colors]="statusColors" emptyText="No open work." />
            </section>
            <section class="od-card" aria-labelledby="stats-h">
              <h2 id="stats-h">My last 30 days</h2>
              <dl class="facts">
                <div><dt>Resolved</dt><dd>{{ d.myStats.resolvedLast30Days }}</dd></div>
                <div><dt>Avg first response</dt><dd>{{ duration(d.myStats.avgFirstResponseMinutes) }}</dd></div>
                <div><dt>Avg resolution</dt><dd>{{ duration(d.myStats.avgResolutionMinutes) }}</dd></div>
                <div><dt>SLA met</dt><dd>{{ d.myStats.slaCompliancePercent === null ? 'no data' : d.myStats.slaCompliancePercent.toFixed(1) + '%' }}</dd></div>
              </dl>
            </section>
          </div>
        </div>

        <section class="od-card" aria-labelledby="activity-h">
          <h2 id="activity-h">Recent activity</h2>
          <od-activity-feed [items]="d.recentActivity" />
        </section>
      }
    </div>
  `,
  styles: `
    .facts { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; margin: 0; }
    dt { font-size: 12px; color: var(--od-text-3); }
    dd { margin: 2px 0 0; font-size: 18px; font-weight: 600; font-variant-numeric: tabular-nums; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AgentDashboardComponent {
  private readonly auth = inject(AuthStore);
  protected readonly view = loadedOnce(() => inject(AnalyticsApi).agent());
  protected readonly firstName = computed(() => this.auth.user()?.displayName.split(' ')[0] ?? '');
  protected readonly statusColors = STATUS_COLORS;
  protected readonly byStatus = computed(() => statusCounts(this.view.data()?.workloadByStatus ?? []));
  protected readonly duration = formatDuration;
}
