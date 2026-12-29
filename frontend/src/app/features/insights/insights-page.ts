import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { AnalyticsApi } from '../../core/api/analytics.api';
import { ReferenceApi } from '../../core/api/reference.api';
import { TeamRef } from '../../core/api/api.models';
import { AuthStore } from '../../core/auth/auth.store';
import { loaded } from '../../core/util/loaded';
import { fullDateTime } from '../../shared/dates';
import { BarListComponent } from '../../shared/charts/bar-list';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { SelectValueDirective } from '../../shared/ui/select-value';

@Component({
  selector: 'od-insights-page',
  imports: [SelectValueDirective, RouterLink, MatButtonModule, PageHeaderComponent, BarListComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Recurring problems" subtitle="What keeps coming back, counted from real tickets.">
        @if (teamChoices().length > 1 || orgWide()) {
          <label class="od-filter">Team
            <select class="od-select" [value]="teamId() ?? ''" (change)="selectTeam($any($event.target).value)">
              @if (orgWide()) {
                <option value="">All teams</option>
              }
              @for (t of teamChoices(); track t.id) {
                <option [value]="t.id">{{ t.name }}</option>
              }
            </select>
          </label>
        }
        <label class="od-filter">Period
          <select class="od-select" [value]="days()" (change)="days.set(+$any($event.target).value)">
            @for (d of dayOptions; track d) {
              <option [value]="d">Last {{ d }} days</option>
            }
          </select>
        </label>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="3" [height]="96" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as d) {
        <section class="od-card" aria-labelledby="ai-h">
          <h2 id="ai-h"><od-icon name="smart_toy" /> Interpretation</h2>
          @if (d.interpretation; as i) {
            <p class="od-pre">{{ i.text }}</p>
            <p class="od-muted od-small"><span class="od-badge od-badge--info">AI generated</span> {{ i.model }} · {{ when(i.generatedAt) }}. Check it against the figures below.</p>
          } @else {
            <p>An AI interpretation is not available{{ d.aiAvailable ? ' right now' : ' on this server' }}. The figures below are plain counts from the ticket database and do not depend on AI.</p>
          }
        </section>

        <div class="od-grid" style="--min: 160px">
          <div class="od-card"><div class="od-muted od-small">Tickets in the period</div><div class="big">{{ d.statistics.totalTickets }}</div></div>
        </div>

        <div class="od-two">
          <section class="od-card" aria-labelledby="cat-h">
            <h2 id="cat-h">Most frequent categories</h2>
            <od-bar-list [items]="d.statistics.topCategories" emptyText="No tickets in this period." />
          </section>
          <section class="od-card" aria-labelledby="kw-h">
            <h2 id="kw-h">Most frequent words</h2>
            <od-bar-list [items]="d.statistics.topKeywords" color="var(--od-c2)" emptyText="Not enough tickets yet." />
          </section>
        </div>

        <section class="od-card" aria-labelledby="gap-h">
          <div class="od-card-head">
            <h2 id="gap-h">Possible knowledge gaps</h2>
            <span class="od-spacer"></span>
            @if (canWrite()) {
              <a mat-stroked-button routerLink="/kb/new">Write an article</a>
            }
          </div>
          <p class="od-muted od-small">Words that appear in several tickets of a category where no published article mentions them.</p>
          @if (d.kbGaps.length === 0) {
            <p class="od-muted">No gap found in this period.</p>
          } @else {
            <div class="od-table-wrap">
              <table class="od-table">
                <thead><tr><th scope="col">Category</th><th scope="col">Word</th><th scope="col" class="od-num">Tickets</th><th scope="col"><span class="sr-only">Open</span></th></tr></thead>
                <tbody>
                  @for (g of d.kbGaps; track g.category + g.keyword) {
                    <tr>
                      <td>{{ g.category }}</td>
                      <td>{{ g.keyword }}</td>
                      <td class="od-num">{{ g.ticketCount }}</td>
                      <td class="actions"><a routerLink="/tickets" [queryParams]="{ q: g.keyword }">See tickets</a></td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>
      }
    </div>
  `,
  styles: `.big { font-size: 28px; font-weight: 650; font-variant-numeric: tabular-nums; } .actions { text-align: right; } h2 od-icon { vertical-align: -4px; margin-right: 4px; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class InsightsPageComponent {
  private readonly api = inject(AnalyticsApi);
  private readonly auth = inject(AuthStore);
  private readonly reference = inject(ReferenceApi);

  protected readonly dayOptions = [7, 14, 30, 60, 90];
  protected readonly days = signal(30);
  protected readonly orgWide = computed(() => this.auth.has('ANALYTICS_ORG'));
  protected readonly canWrite = computed(() => this.auth.has('KB_EDIT'));
  protected readonly when = fullDateTime;
  /** A team lead must name one of their teams; an administrator may look at everything. */
  protected readonly teamId = signal<string | null>(this.initialTeam());
  protected readonly teamChoices = signal<TeamRef[]>(this.ledTeams());

  protected readonly view = loaded(
    () => ({ teamId: this.teamId(), days: this.days() }),
    (p) => this.api.insights(p.teamId, p.days),
  );

  constructor() {
    if (this.orgWide() && this.auth.has('TEAM_VIEW')) {
      this.reference.teamDirectory().subscribe({ next: (teams) => this.teamChoices.set(teams), error: () => undefined });
    }
  }

  protected selectTeam(value: string): void {
    this.teamId.set(value === '' ? null : value);
  }

  private ledTeams(): TeamRef[] {
    return (this.auth.user()?.teams ?? []).filter((t) => t.teamRole === 'LEAD').map((t) => ({ id: t.teamId, name: t.teamName }));
  }

  private initialTeam(): string | null {
    return this.auth.has('ANALYTICS_ORG') ? null : (this.ledTeams()[0]?.id ?? null);
  }
}
