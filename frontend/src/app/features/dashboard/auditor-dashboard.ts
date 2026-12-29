import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AnalyticsApi } from '../../core/api/analytics.api';
import { loadedOnce } from '../../core/util/loaded';
import { BarListComponent } from '../../shared/charts/bar-list';
import { labelize } from '../../shared/labels';
import { AuditRowsComponent } from '../../shared/ui/audit-rows';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { StatTileComponent } from '../../shared/ui/stat-tile';

@Component({
  selector: 'od-auditor-dashboard',
  imports: [RouterLink, PageHeaderComponent, StatTileComponent, BarListComponent, AuditRowsComponent, LoadingComponent, ErrorStateComponent],
  template: `
    <div class="od-page od-stack" style="--gap: 20px">
      <od-page-header title="Audit overview" subtitle="Read-only view of the audit trail. No ticket content is shown here." />

      @if (view.loading()) {
        <od-loading [count]="3" [height]="96" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as d) {
        <div class="od-grid" style="--min: 190px">
          <od-stat label="Events, last 24 hours" [value]="d.eventsLast24h" icon="history" link="/audit" />
          <od-stat label="Events, last 7 days" [value]="d.eventsLast7d" icon="date_range" link="/audit" />
          <od-stat label="Administrative changes (30 days)" [value]="d.adminChangesLast30d" icon="admin_panel_settings" link="/audit" />
          <od-stat label="Permission changes (30 days)" [value]="d.permissionChangesLast30d" icon="key" link="/audit" />
          <od-stat label="SLA breaches (30 days)" [value]="d.slaBreachesLast30d" icon="error" [tone]="d.slaBreachesLast30d > 0 ? 'warning' : 'neutral'" />
        </div>
        <div class="od-two">
          <section class="od-card" aria-labelledby="recent-h">
            <div class="od-card-head">
              <h2 id="recent-h">Latest events</h2>
              <span class="od-spacer"></span>
              <a routerLink="/audit">Open the audit log</a>
            </div>
            <od-audit-rows [events]="d.recentEvents" />
          </section>
          <section class="od-card" aria-labelledby="mix-h">
            <h2 id="mix-h">Events by action (7 days)</h2>
            <od-bar-list [items]="actions()" emptyText="No events in the last 7 days." />
          </section>
        </div>
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditorDashboardComponent {
  protected readonly view = loadedOnce(() => inject(AnalyticsApi).auditor());
  protected readonly actions = computed(() => (this.view.data()?.actionBreakdown ?? []).map((a) => ({ ...a, label: labelize(a.label) })));
}
