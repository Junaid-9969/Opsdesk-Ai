import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { AuthStore } from '../../core/auth/auth.store';
import { AdminDashboardComponent } from './admin-dashboard';
import { AgentDashboardComponent } from './agent-dashboard';
import { AuditorDashboardComponent } from './auditor-dashboard';
import { EmployeeDashboardComponent } from './employee-dashboard';
import { TeamAnalyticsComponent } from './team-analytics';

/** Everyone lands here; the most senior role decides which dashboard they see. Each one calls its own endpoint. */
@Component({
  selector: 'od-dashboard-home',
  imports: [AdminDashboardComponent, AgentDashboardComponent, AuditorDashboardComponent, EmployeeDashboardComponent, TeamAnalyticsComponent],
  template: `
    @switch (auth.primaryRole()) {
      @case ('ADMIN') {
        <od-admin-dashboard />
      }
      @case ('AUDITOR') {
        <od-auditor-dashboard />
      }
      @case ('TEAM_LEAD') {
        <od-team-analytics heading="Team dashboard" />
      }
      @case ('AGENT') {
        <od-agent-dashboard />
      }
      @default {
        <od-employee-dashboard />
      }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardHomeComponent {
  protected readonly auth = inject(AuthStore);
}
