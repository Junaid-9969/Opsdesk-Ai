import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { AnalyticsApi } from '../../core/api/analytics.api';
import { AuthStore } from '../../core/auth/auth.store';
import { loadedOnce } from '../../core/util/loaded';
import { ActivityFeedComponent } from '../../shared/ui/activity-feed';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { StatTileComponent } from '../../shared/ui/stat-tile';
import { TicketRowsComponent } from '../../shared/ui/ticket-rows';

@Component({
  selector: 'od-employee-dashboard',
  imports: [RouterLink, MatButtonModule, PageHeaderComponent, StatTileComponent, TicketRowsComponent, ActivityFeedComponent, LoadingComponent, ErrorStateComponent, IconComponent],
  template: `
    <div class="od-page od-stack" style="--gap: 20px">
      <od-page-header [title]="'Hello, ' + firstName()" subtitle="Your tickets and what needs your attention.">
        @if (canCreate()) {
          <a mat-flat-button routerLink="/tickets/new"><od-icon name="add" [size]="18" /> New ticket</a>
        }
        <a mat-stroked-button routerLink="/kb"><od-icon name="menu_book" [size]="18" /> Search help articles</a>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="3" [height]="96" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as d) {
        <div class="od-grid" style="--min: 210px">
          <od-stat label="Open tickets" [value]="d.openTickets" icon="confirmation_number" link="/tickets" [query]="{ scope: 'MY_REQUESTS', open: true }" />
          <od-stat
            label="Waiting for your response"
            [value]="d.waitingForResponse"
            icon="reply"
            [tone]="d.waitingForResponse > 0 ? 'warning' : 'neutral'"
            hint="The support team asked you something"
            link="/tickets"
            [query]="{ scope: 'MY_REQUESTS', status: 'WAITING_FOR_USER' }"
          />
          <od-stat label="Resolved in the last 30 days" [value]="d.resolvedLast30Days" icon="task_alt" tone="success" />
        </div>
        <div class="od-two">
          <section class="od-card" aria-labelledby="recent-h">
            <div class="od-card-head">
              <h2 id="recent-h">Your recent tickets</h2>
              <span class="od-spacer"></span>
              <a routerLink="/tickets" [queryParams]="{ scope: 'MY_REQUESTS' }">View all</a>
            </div>
            <od-ticket-rows [tickets]="d.recentTickets" [showSla]="false" emptyText="You have not created a ticket yet. Something broken or missing? Create one." />
          </section>
          <section class="od-card" aria-labelledby="activity-h">
            <h2 id="activity-h">Recent activity</h2>
            <od-activity-feed [items]="d.recentActivity" />
          </section>
        </div>
      }
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EmployeeDashboardComponent {
  private readonly auth = inject(AuthStore);
  protected readonly view = loadedOnce(() => inject(AnalyticsApi).employee());
  protected readonly canCreate = computed(() => this.auth.has('TICKET_CREATE'));
  protected readonly firstName = computed(() => this.auth.user()?.displayName.split(' ')[0] ?? '');
}
