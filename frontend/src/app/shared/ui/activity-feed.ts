import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ActivityItem } from '../../core/api/api.models';
import { RelativeTimePipe } from '../pipes';

@Component({
  selector: 'od-activity-feed',
  imports: [RouterLink, RelativeTimePipe],
  template: `
    @if (items().length === 0) {
      <p class="od-muted">Nothing has happened yet.</p>
    } @else {
      <ol class="feed">
        @for (item of items(); track $index) {
          <li>
            <span class="dot" aria-hidden="true"></span>
            <div>
              <div class="text">
                @if (item.ticketId) {
                  <a [routerLink]="['/tickets', item.ticketId]"><b>{{ item.ticketNumber }}</b></a>
                }
                {{ item.summary }}
              </div>
              <div class="od-muted od-small" [title]="item.at">{{ item.at | relTime }}</div>
            </div>
          </li>
        }
      </ol>
    }
  `,
  styles: `
    .feed { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 14px; }
    li { display: flex; gap: 12px; }
    .dot { flex: none; width: 8px; height: 8px; border-radius: 50%; background: var(--od-primary); margin-top: 7px; }
    .text { overflow-wrap: anywhere; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ActivityFeedComponent {
  readonly items = input.required<ActivityItem[]>();
}
