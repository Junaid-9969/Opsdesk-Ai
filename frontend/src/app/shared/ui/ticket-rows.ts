import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TicketSummary } from '../../core/api/api.models';
import { RelativeTimePipe } from '../pipes';
import { PriorityBadgeComponent, SlaBadgeComponent, StatusBadgeComponent } from './badges';

/** Compact ticket list for dashboards: number, title, status, priority, SLA, last change. Each row opens the ticket. */
@Component({
  selector: 'od-ticket-rows',
  imports: [RouterLink, StatusBadgeComponent, PriorityBadgeComponent, SlaBadgeComponent, RelativeTimePipe],
  template: `
    @if (tickets().length === 0) {
      <p class="od-muted none">{{ emptyText() }}</p>
    } @else {
      <ul class="rows">
        @for (t of tickets(); track t.id) {
          <li>
            <a class="row" [routerLink]="['/tickets', t.id]">
              <span class="num od-mono">{{ t.ticketNumber }}</span>
              <span class="title od-truncate">{{ t.title }}</span>
              <span class="meta">
                <od-status [status]="t.status" [staff]="staff()" />
                <od-priority [priority]="t.priority" />
                @if (showSla() && t.slaState !== 'NONE') {
                  <od-sla [state]="t.slaState" />
                }
              </span>
              <span class="when od-muted od-small" [title]="t.updatedAt">{{ t.updatedAt | relTime }}</span>
            </a>
          </li>
        }
      </ul>
    }
  `,
  styles: `
    .rows { list-style: none; margin: 0; padding: 0; }
    li + li { border-top: 1px solid var(--od-border); }
    .row { display: grid; grid-template-columns: 92px minmax(0, 1fr) auto 76px; gap: 12px; align-items: center; padding: 10px 6px; color: inherit; border-radius: 8px; }
    .row:hover { background: var(--od-surface-2); text-decoration: none; }
    .num { color: var(--od-text-3); }
    .title { font-weight: 500; }
    .meta { display: flex; gap: 6px; flex-wrap: wrap; justify-content: flex-end; }
    .when { text-align: right; }
    .none { padding: 12px 0; }
    @media (max-width: 720px) {
      .row { grid-template-columns: minmax(0, 1fr) auto; }
      .num { grid-column: 1; }
      .when { grid-column: 2; grid-row: 1; }
      .title { grid-column: 1 / -1; }
      .meta { grid-column: 1 / -1; justify-content: flex-start; }
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TicketRowsComponent {
  readonly tickets = input.required<TicketSummary[]>();
  readonly emptyText = input('No tickets.');
  readonly staff = input(false);
  readonly showSla = input(true);
}
