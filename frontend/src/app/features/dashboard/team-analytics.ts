import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { firstValueFrom } from 'rxjs';
import { AnalyticsApi } from '../../core/api/analytics.api';
import { saveBlob, fileNameFrom } from '../../core/api/http';
import { AuthStore } from '../../core/auth/auth.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { loaded } from '../../core/util/loaded';
import { BarListComponent } from '../../shared/charts/bar-list';
import { DonutComponent } from '../../shared/charts/donut';
import { LineChartComponent } from '../../shared/charts/line-chart';
import { shortDate, utcDate } from '../../shared/dates';
import { PRIORITY_COLORS, STATUS_COLORS, enumCounts, statusCounts } from '../../shared/labels';
import { formatDuration } from '../../shared/pipes';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { StatTileComponent } from '../../shared/ui/stat-tile';
import { SelectValueDirective } from '../../shared/ui/select-value';
import { oneOf, queryParamSignal, uuid } from '../../core/util/query-param-signal';

/**
 * Team analytics: one team, or the whole organisation for administrators. Used as the team lead's dashboard and as the
 * Analytics page. Every number comes from one request; the period and the team are the only inputs.
 */
const DAY_OPTIONS = [7, 14, 30, 60, 90] as const;

@Component({
  selector: 'od-team-analytics',
  imports: [SelectValueDirective, RouterLink, MatButtonModule, PageHeaderComponent, StatTileComponent, LineChartComponent, DonutComponent, BarListComponent, LoadingComponent, ErrorStateComponent, IconComponent],
  templateUrl: './team-analytics.html',
  styleUrl: './team-analytics.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TeamAnalyticsComponent {
  private readonly api = inject(AnalyticsApi);
  private readonly auth = inject(AuthStore);
  private readonly toast = inject(ToastService);

  readonly heading = input('Team dashboard');
  readonly showExport = input(false);

  protected readonly dayOptions = DAY_OPTIONS;
  protected readonly days = queryParamSignal('days', 30, oneOf(DAY_OPTIONS));
  protected readonly exporting = signal(false);
  protected readonly orgWide = computed(() => this.auth.has('ANALYTICS_ORG'));
  /** Administrators start with the whole organisation; a team lead starts with a team they lead (the API requires one). */
  protected readonly teamId = queryParamSignal<string | null>('team', this.initialTeam(), uuid);

  protected readonly view = loaded(
    () => ({ teamId: this.teamId(), days: this.days() }),
    (p) => this.api.team(p.teamId, p.days),
  );

  protected readonly statusColors = STATUS_COLORS;
  protected readonly priorityColors = PRIORITY_COLORS;
  protected readonly duration = formatDuration;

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
      priority: enumCounts(d.volumeByPriority),
    };
  });

  protected readonly subtitle = computed(() => {
    const team = this.view.data()?.team;
    return team ? `${team.name}, last ${this.days()} days` : `All teams, last ${this.days()} days`;
  });

  protected selectTeam(value: string): void {
    this.teamId.set(value === '' ? null : value);
  }

  protected selectDays(value: string): void {
    this.days.set(Number(value));
  }

  protected async exportCsv(): Promise<void> {
    if (this.exporting()) {
      return;
    }
    this.exporting.set(true);
    const from = utcDate(this.days() - 1);
    const to = utcDate(0);
    try {
      const response = await firstValueFrom(this.api.ticketReport(from, to, this.teamId() ?? this.view.data()?.team?.id ?? null));
      if (response.body) {
        saveBlob(response.body, fileNameFrom(response.headers.get('Content-Disposition'), `tickets_${from}_${to}.csv`));
      }
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.exporting.set(false);
    }
  }

  private initialTeam(): string | null {
    if (this.auth.has('ANALYTICS_ORG')) {
      return null;
    }
    return this.auth.user()?.teams.find((t) => t.teamRole === 'LEAD')?.teamId ?? null;
  }
}
