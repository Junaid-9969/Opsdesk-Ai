import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AnalyticsApi } from '../../core/api/analytics.api';
import { AuthStore } from '../../core/auth/auth.store';
import { loaded } from '../../core/util/loaded';
import { BarListComponent } from '../../shared/charts/bar-list';
import { DonutComponent } from '../../shared/charts/donut';
import { LineChartComponent } from '../../shared/charts/line-chart';
import { shortDate } from '../../shared/dates';
import { PRIORITY_COLORS, STATUS_COLORS, enumCounts, labelize, statusCounts } from '../../shared/labels';
import { formatDuration, relativeTime } from '../../shared/pipes';
import { AuditRowsComponent } from '../../shared/ui/audit-rows';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { StatTileComponent } from '../../shared/ui/stat-tile';
import { SelectValueDirective } from '../../shared/ui/select-value';
import { oneOf, queryParamSignal } from '../../core/util/query-param-signal';

@Component({
  selector: 'od-admin-dashboard',
  imports: [SelectValueDirective, RouterLink, PageHeaderComponent, StatTileComponent, LineChartComponent, DonutComponent, BarListComponent, AuditRowsComponent, LoadingComponent, ErrorStateComponent],
  template: `
    <div class="od-page od-stack" style="--gap: 20px">
      <od-page-header title="Organisation overview" [subtitle]="'All teams, last ' + days() + ' days'">
        <label class="od-filter">Period
          <select class="od-select" [value]="days()" (change)="days.set(+$any($event.target).value)">
            @for (option of dayOptions; track option) {
              <option [value]="option">Last {{ option }} days</option>
            }
          </select>
        </label>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="3" [height]="96" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (vm(); as v) {
        <div class="od-grid" style="--min: 170px">
          <od-stat label="Open tickets" [value]="v.d.openTickets" icon="confirmation_number" [hint]="v.d.totalTickets + ' tickets in total'" link="/tickets" [query]="{ scope: 'ALL', open: true }" />
          <od-stat label="Overdue" [value]="v.d.overdue" icon="error" [tone]="v.d.overdue > 0 ? 'danger' : 'neutral'" link="/tickets" [query]="{ scope: 'ALL', overdue: true }" />
          <od-stat label="Unassigned" [value]="v.d.unassigned" icon="inbox" [tone]="v.d.unassigned > 0 ? 'warning' : 'neutral'" link="/tickets" [query]="{ scope: 'ALL', assignment: 'UNASSIGNED', open: true }" />
          <od-stat label="Created" [value]="v.d.createdInPeriod" icon="add_circle" [hint]="'last ' + v.d.periodDays + ' days'" />
          <od-stat label="Resolved" [value]="v.d.resolvedInPeriod" icon="task_alt" tone="success" [hint]="'last ' + v.d.periodDays + ' days'" />
          <od-stat label="SLA compliance" [value]="v.d.slaCompliancePercent === null ? 'no data' : v.d.slaCompliancePercent.toFixed(1) + '%'" icon="timer" hint="Resolution deadlines met" />
          <od-stat label="Avg first response" [value]="duration(v.d.avgFirstResponseMinutes)" icon="reply" hint="Calendar time" />
          <od-stat label="Avg resolution" [value]="duration(v.d.avgResolutionMinutes)" icon="schedule" hint="Calendar time" />
          <od-stat label="Active users" [value]="v.d.activeUsers" icon="group" link="/admin/users" />
          <od-stat label="Teams" [value]="v.d.teamCount" icon="groups" link="/teams" />
        </div>

        <div class="od-two">
          <section class="od-card" aria-labelledby="flow-h">
            <h2 id="flow-h">Created and resolved per day</h2>
            <od-line-chart [labels]="v.dayLabels" [series]="v.flow" [legend]="true" ariaLabel="Tickets created and resolved per day" />
          </section>
          <section class="od-card" aria-labelledby="sla-h">
            <h2 id="sla-h">SLA compliance per day</h2>
            @if (v.slaHasData) {
              <od-line-chart [labels]="v.slaLabels" [series]="v.sla" [yMax]="100" unit="%" ariaLabel="SLA compliance per day" />
            } @else {
              <p class="od-muted">No SLA deadline concluded in this period.</p>
            }
          </section>
        </div>

        <div class="od-grid" style="--min: 280px">
          <section class="od-card" aria-labelledby="status-h">
            <h2 id="status-h">By status</h2>
            <od-donut [items]="v.status" [colors]="statusColors" ariaLabel="Tickets by status" />
          </section>
          <section class="od-card" aria-labelledby="prio-h">
            <h2 id="prio-h">By priority</h2>
            <od-donut [items]="v.priority" [colors]="priorityColors" ariaLabel="Tickets by priority" />
          </section>
          <section class="od-card" aria-labelledby="cat-h">
            <h2 id="cat-h">By category</h2>
            <od-bar-list [items]="v.d.categoryDistribution" />
          </section>
        </div>

        <div class="od-two">
          <section class="od-card" aria-labelledby="perf-h">
            <h2 id="perf-h">Agent performance</h2>
            @if (v.d.agentPerformance.length === 0) {
              <p class="od-muted">No agent activity in this period.</p>
            } @else {
              <div class="od-table-wrap">
                <table class="od-table">
                  <thead><tr><th>Agent</th><th class="od-num">Open now</th><th class="od-num">Resolved</th><th class="od-num">Avg resolution</th></tr></thead>
                  <tbody>
                    @for (a of v.d.agentPerformance; track a.userId) {
                      <tr>
                        <td>{{ a.displayName }}</td>
                        <td class="od-num">{{ a.open }}</td>
                        <td class="od-num">{{ a.resolvedInPeriod }}</td>
                        <td class="od-num">{{ duration(a.avgResolutionMinutes) }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          </section>

          <div class="od-stack">
            <section class="od-card" aria-labelledby="health-h">
              <div class="od-card-head">
                <h2 id="health-h">System health</h2>
                <span class="od-spacer"></span>
                <a routerLink="/admin/system">Details</a>
              </div>
              <ul class="health">
                <li><span>Database</span><span class="od-badge" [class.od-badge--success]="v.d.health.database.status === 'UP'" [class.od-badge--danger]="v.d.health.database.status !== 'UP'">{{ v.d.health.database.status }}</span></li>
                <li><span>AI assistant</span><span class="od-badge" [class.od-badge--success]="v.d.health.ai.state === 'CONFIGURED'" [class.od-badge--warning]="v.d.health.ai.state !== 'CONFIGURED'">{{ label(v.d.health.ai.state) }}</span></li>
                <li><span>E-mail</span><span class="od-badge">{{ v.d.health.email.mode === 'SMTP' ? 'SMTP' : 'Log only' }}</span></li>
                <li><span>Attachments</span><span class="od-badge">{{ label(v.d.health.storage.mode) }}</span></li>
                <li><span>SLA check last ran</span><span class="od-small">{{ ago(v.d.health.scheduler.slaCheckLastRunAt) }}</span></li>
              </ul>
            </section>
            <section class="od-card" aria-labelledby="audit-h">
              <div class="od-card-head">
                <h2 id="audit-h">Recent changes</h2>
                <span class="od-spacer"></span>
                <a routerLink="/audit">Audit log</a>
              </div>
              <od-audit-rows [events]="v.d.recentAuditEvents" />
            </section>
          </div>
        </div>
      }
    </div>
  `,
  styles: `
    .health { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 10px; }
    .health li { display: flex; justify-content: space-between; align-items: center; gap: 12px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AdminDashboardComponent {
  private readonly api = inject(AnalyticsApi);
  protected readonly auth = inject(AuthStore);
  protected readonly dayOptions = [7, 14, 30, 60, 90];
  protected readonly days = queryParamSignal('days', 30, oneOf([7, 14, 30, 60, 90]));
  protected readonly view = loaded(
    () => this.days(),
    (days) => this.api.admin(days),
  );
  protected readonly statusColors = STATUS_COLORS;
  protected readonly priorityColors = PRIORITY_COLORS;
  protected readonly duration = formatDuration;
  protected readonly label = labelize;
  protected readonly ago = (value: string | null): string => (value ? relativeTime(value) : 'never');

  protected readonly vm = computed(() => {
    const d = this.view.data();
    if (!d) {
      return null;
    }
    return {
      d,
      dayLabels: d.openVsResolved.map((p) => shortDate(p.date)),
      flow: [
        { name: 'Created', values: d.openVsResolved.map((p) => p.opened), color: 'var(--od-c1)' },
        { name: 'Resolved', values: d.openVsResolved.map((p) => p.resolved), color: 'var(--od-c2)' },
      ],
      slaLabels: d.slaTrend.map((p) => shortDate(p.date)),
      sla: [{ name: 'SLA compliance', values: d.slaTrend.map((p) => p.compliancePercent), color: 'var(--od-c2)' }],
      slaHasData: d.slaTrend.some((p) => p.compliancePercent !== null),
      status: statusCounts(d.statusDistribution),
      priority: enumCounts(d.priorityDistribution),
    };
  });
}
