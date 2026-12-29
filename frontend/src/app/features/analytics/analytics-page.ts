import { ChangeDetectionStrategy, Component } from '@angular/core';
import { TeamAnalyticsComponent } from '../dashboard/team-analytics';

/** The analytics page is the team analytics view with the CSV export switched on. */
@Component({
  selector: 'od-analytics-page',
  imports: [TeamAnalyticsComponent],
  template: '<od-team-analytics heading="Analytics" [showExport]="true" />',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnalyticsPageComponent {}
