import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LabelCount } from '../../core/api/api.models';

/** Horizontal bars with the value written next to each: the simplest honest way to compare counts across categories. */
@Component({
  selector: 'od-bar-list',
  template: `
    @if (rows().length === 0) {
      <p class="od-muted">{{ emptyText() }}</p>
    } @else {
      <ul class="bars">
        @for (row of rows(); track row.label) {
          <li>
            <span class="label od-truncate" [title]="row.label">{{ row.label }}</span>
            <span class="track" aria-hidden="true"><span class="fill" [style.width.%]="row.percent" [style.background]="row.color"></span></span>
            <span class="value">{{ row.value }}</span>
          </li>
        }
      </ul>
    }
  `,
  styles: `
    .bars { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 9px; }
    li { display: grid; grid-template-columns: minmax(80px, 34%) 1fr auto; align-items: center; gap: 10px; font-size: 13px; }
    .track { height: 10px; border-radius: 99px; background: var(--od-surface-3); overflow: hidden; }
    .fill { display: block; height: 100%; border-radius: 99px; min-width: 2px; }
    .value { font-variant-numeric: tabular-nums; font-weight: 600; min-width: 24px; text-align: right; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BarListComponent {
  readonly items = input.required<LabelCount[]>();
  readonly color = input('var(--od-c1)');
  /** Optional colour per label (for example the status colours). */
  readonly colors = input<Record<string, string>>({});
  readonly emptyText = input('Nothing to show for this period.');
  protected readonly rows = computed(() => {
    const items = this.items();
    const max = Math.max(1, ...items.map((i) => i.count));
    return items.map((i) => ({
      label: i.label,
      value: i.count,
      percent: i.count === 0 ? 0 : Math.max(2, (i.count / max) * 100),
      color: this.colors()[i.label] ?? this.color(),
    }));
  });
}
