import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { AuditEvent } from '../../core/api/api.models';
import { RelativeTimePipe } from '../pipes';

/** The last few audit events as a short list (dashboards). The full, filterable log is a page of its own. */
@Component({
  selector: 'od-audit-rows',
  imports: [RelativeTimePipe],
  template: `
    @if (events().length === 0) {
      <p class="od-muted">No events recorded yet.</p>
    } @else {
      <ul class="rows">
        @for (e of events(); track e.id) {
          <li>
            <span class="what"><b>{{ e.actor?.displayName ?? 'System' }}</b> {{ e.summary }}</span>
            <span class="od-muted od-small" [title]="e.occurredAt">{{ e.occurredAt | relTime }}</span>
          </li>
        }
      </ul>
    }
  `,
  styles: `
    .rows { list-style: none; margin: 0; padding: 0; }
    li { display: flex; justify-content: space-between; gap: 16px; padding: 9px 0; border-top: 1px solid var(--od-border); }
    li:first-child { border-top: 0; }
    .what { overflow-wrap: anywhere; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditRowsComponent {
  readonly events = input.required<AuditEvent[]>();
}
