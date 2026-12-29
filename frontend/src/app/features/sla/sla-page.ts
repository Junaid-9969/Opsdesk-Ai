import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { BusinessCalendar, SlaPolicy } from '../../core/api/api.models';
import { SlaApi } from '../../core/api/sla.api';
import { AuthStore } from '../../core/auth/auth.store';
import { ToastService } from '../../core/ui/toast.service';
import { loadedOnce } from '../../core/util/loaded';
import { labelize } from '../../shared/labels';
import { formatDuration } from '../../shared/pipes';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { CalendarDialogComponent, PolicyDialogComponent } from './sla-dialogs';

const DAY_NAMES = ['', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

@Component({
  selector: 'od-sla-page',
  imports: [MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack" style="--gap: 24px">
      <od-page-header title="Service level policies" subtitle="How fast tickets must get a first response and a resolution, by type and priority." />

      <section class="od-stack" aria-labelledby="pol-h">
        <div class="od-row">
          <h2 id="pol-h">Policies</h2>
          <span class="od-spacer"></span>
          @if (canManage()) {
            <button mat-flat-button type="button" (click)="newPolicy()"><od-icon name="add" [size]="18" /> New policy</button>
          }
        </div>
        @if (policies.loading()) {
          <od-loading [count]="4" [height]="44" />
        } @else if (policies.error(); as err) {
          <od-error-state [message]="err.message" (retry)="policies.reload()" />
        } @else if (policies.data(); as list) {
          @if (list.length === 0) {
            <div class="od-card"><od-empty icon="timer" title="No SLA policy yet" message="Without a policy, tickets have no deadline." /></div>
          } @else {
            <div class="od-table-wrap">
              <table class="od-table">
                <caption class="sr-only">SLA policies</caption>
                <thead>
                  <tr><th scope="col">Policy</th><th scope="col">Type</th><th scope="col">Priority</th><th scope="col">First response</th><th scope="col">Resolution</th><th scope="col">Warn at</th><th scope="col">Hours</th><th scope="col">Status</th>@if (canManage()) {<th scope="col"><span class="sr-only">Actions</span></th>}</tr>
                </thead>
                <tbody>
                  @for (p of list; track p.id) {
                    <tr>
                      <td class="name">{{ p.name }}</td>
                      <td>{{ p.ticketType === 'INCIDENT' ? 'Incident' : 'Service request' }}</td>
                      <td>{{ label(p.priority) }}</td>
                      <td>{{ duration(p.firstResponseMinutes) }}</td>
                      <td>{{ duration(p.resolutionMinutes) }}</td>
                      <td>{{ p.escalationThresholdPercent }}%</td>
                      <td>{{ p.businessCalendarName ?? '24 × 7' }}</td>
                      <td><span class="od-badge" [class.od-badge--success]="p.active">{{ p.active ? 'Active' : 'Inactive' }}</span></td>
                      @if (canManage()) {
                        <td class="actions"><button mat-button type="button" (click)="editPolicy(p)" [attr.aria-label]="'Edit ' + p.name">Edit</button></td>
                      }
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        }
        <p class="od-muted od-small">Times are working time inside the chosen hours. A policy applies to tickets created after it is saved; existing tickets keep the deadline they were given.</p>
      </section>

      <section class="od-stack" aria-labelledby="cal-h">
        <div class="od-row">
          <h2 id="cal-h">Working hours</h2>
          <span class="od-spacer"></span>
          @if (canManage()) {
            <button mat-stroked-button type="button" (click)="newCalendar()"><od-icon name="add" [size]="18" /> New working hours</button>
          }
        </div>
        @if (calendars.data(); as list) {
          <ul class="cals">
            @for (c of list; track c.id) {
              <li class="od-card">
                <div class="od-row">
                  <h3>{{ c.name }}</h3>
                  <span class="od-spacer"></span>
                  @if (canManage()) {
                    <button mat-button type="button" (click)="editCalendar(c)" [attr.aria-label]="'Edit ' + c.name">Edit</button>
                  }
                </div>
                <p class="od-small">{{ days(c) }}, {{ c.startTime }}–{{ c.endTime }} ({{ c.timezone }})</p>
                <p class="od-muted od-small">{{ c.holidays.length }} {{ c.holidays.length === 1 ? 'holiday' : 'holidays' }} defined</p>
              </li>
            } @empty {
              <li class="od-muted">No working hours defined. Policies without hours run around the clock.</li>
            }
          </ul>
        } @else if (calendars.error(); as err) {
          <od-error-state [message]="err.message" (retry)="calendars.reload()" />
        }
      </section>
    </div>
  `,
  styles: `
    .name { font-weight: 600; } .actions { text-align: right; }
    .cals { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(300px, 1fr)); gap: 16px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SlaPageComponent {
  private readonly api = inject(SlaApi);
  private readonly auth = inject(AuthStore);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);

  protected readonly policies = loadedOnce(() => this.api.policies());
  protected readonly calendars = loadedOnce(() => this.api.calendars());
  protected readonly canManage = computed(() => this.auth.has('SLA_MANAGE'));
  protected readonly label = labelize;
  protected readonly duration = formatDuration;

  protected days(calendar: BusinessCalendar): string {
    const sorted = [...calendar.workDays].sort((a, b) => a - b);
    const consecutive = sorted.every((d, i) => i === 0 || d === sorted[i - 1] + 1);
    return consecutive && sorted.length > 2 ? `${DAY_NAMES[sorted[0]]}–${DAY_NAMES[sorted[sorted.length - 1]]}` : sorted.map((d) => DAY_NAMES[d]).join(', ');
  }

  protected async newPolicy(): Promise<void> {
    await this.openPolicy(undefined);
  }

  protected async editPolicy(policy: SlaPolicy): Promise<void> {
    await this.openPolicy(policy);
  }

  private async openPolicy(policy: SlaPolicy | undefined): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog.open(PolicyDialogComponent, { data: { policy, calendars: this.calendars.data() ?? [] }, width: '560px', maxWidth: '94vw' }).afterClosed(),
    );
    if (saved) {
      this.toast.success('Policy saved');
      this.policies.reload();
    }
  }

  protected async newCalendar(): Promise<void> {
    await this.openCalendar(undefined);
  }

  protected async editCalendar(calendar: BusinessCalendar): Promise<void> {
    await this.openCalendar(calendar);
  }

  private async openCalendar(calendar: BusinessCalendar | undefined): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(CalendarDialogComponent, { data: { calendar }, width: '580px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success('Working hours saved');
      this.calendars.reload();
      this.policies.reload();
    }
  }
}
