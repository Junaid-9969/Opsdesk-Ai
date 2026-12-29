import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { LabelCount } from '../../core/api/api.models';

const PALETTE = ['var(--od-c1)', 'var(--od-c2)', 'var(--od-c3)', 'var(--od-c4)', 'var(--od-c5)', 'var(--od-c6)'];

/** A distribution as a ring with a legend that repeats every number, so colour is never the only carrier of meaning. */
@Component({
  selector: 'od-donut',
  template: `
    <div class="wrap">
      <svg viewBox="0 0 42 42" class="ring" role="img" [attr.aria-label]="ariaLabel()">
        <circle cx="21" cy="21" r="15.9155" fill="none" class="back" stroke-width="6" />
        @for (arc of arcs(); track arc.label) {
          <circle cx="21" cy="21" r="15.9155" fill="none" [attr.stroke]="arc.color" stroke-width="6"
                  [attr.stroke-dasharray]="arc.dash" [attr.stroke-dashoffset]="arc.offset" transform="rotate(-90 21 21)" />
        }
        <text x="21" y="20.5" text-anchor="middle" class="total">{{ total() }}</text>
        <text x="21" y="26" text-anchor="middle" class="caption">{{ centerLabel() }}</text>
      </svg>
      <ul class="legend">
        @for (arc of arcs(); track arc.label) {
          <li>
            <i [style.background]="arc.color"></i>
            <span class="name od-truncate">{{ arc.label }}</span>
            <span class="num">{{ arc.value }}</span>
            <span class="pct od-muted">{{ arc.percent }}%</span>
          </li>
        }
      </ul>
    </div>
  `,
  styles: `
    .wrap { display: flex; flex-wrap: wrap; align-items: center; gap: 16px 24px; }
    .ring { width: 150px; height: 150px; flex: none; }
    .back { stroke: var(--od-surface-3); }
    .total { fill: var(--od-text); font-size: 7px; font-weight: 700; }
    .caption { fill: var(--od-text-3); font-size: 2.6px; }
    .legend { list-style: none; margin: 0; padding: 0; flex: 1 1 160px; display: flex; flex-direction: column; gap: 6px; min-width: 0; }
    li { display: grid; grid-template-columns: 10px minmax(0, 1fr) auto 44px; align-items: center; gap: 8px; font-size: 13px; }
    i { width: 10px; height: 10px; border-radius: 3px; }
    .num { font-weight: 600; font-variant-numeric: tabular-nums; }
    .pct { text-align: right; font-variant-numeric: tabular-nums; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DonutComponent {
  readonly items = input.required<LabelCount[]>();
  readonly colors = input<Record<string, string>>({});
  readonly centerLabel = input('tickets');
  readonly ariaLabel = input('Distribution');

  protected readonly total = computed(() => this.items().reduce((sum, i) => sum + i.count, 0));
  protected readonly arcs = computed(() => {
    const total = this.total();
    let offset = 0;
    return this.items().map((item, index) => {
      const share = total === 0 ? 0 : (item.count / total) * 100;
      const arc = {
        label: item.label,
        value: item.count,
        percent: Math.round(share),
        color: this.colors()[item.label] ?? PALETTE[index % PALETTE.length],
        dash: `${share.toFixed(3)} ${(100 - share).toFixed(3)}`,
        offset: (-offset).toFixed(3),
      };
      offset += share;
      return arc;
    });
  });
}
