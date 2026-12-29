import { ChangeDetectionStrategy, Component, ElementRef, afterNextRender, computed, inject, input, signal } from '@angular/core';

export interface LineSeries {
  name: string;
  values: Array<number | null>;
  /** Any CSS colour, normally a --od-c* variable. */
  color: string;
}

const PAD = { left: 42, right: 12, top: 12, bottom: 28 };

/**
 * A responsive SVG line chart for daily series. Null values leave a gap instead of a false zero. Hovering a column shows
 * every series' value for that day (native tooltip), and a visually hidden table carries the same numbers for screen readers.
 */
@Component({
  selector: 'od-line-chart',
  template: `
    <figure class="chart">
      <svg [attr.width]="width()" [attr.height]="height()" role="img" [attr.aria-label]="ariaLabel()">
        @for (tick of ticks(); track tick.y) {
          <line [attr.x1]="pad.left" [attr.x2]="width() - pad.right" [attr.y1]="tick.y" [attr.y2]="tick.y" class="grid" />
          <text [attr.x]="pad.left - 6" [attr.y]="tick.y + 4" text-anchor="end" class="axis">{{ tick.label }}</text>
        }
        @for (label of xLabels(); track label.i) {
          <text [attr.x]="label.x" [attr.y]="height() - 8" text-anchor="middle" class="axis">{{ label.text }}</text>
        }
        @for (line of lines(); track line.name) {
          @for (segment of line.segments; track $index) {
            <path [attr.d]="segment" fill="none" [attr.stroke]="line.color" stroke-width="2" stroke-linejoin="round" stroke-linecap="round" />
          }
          @for (dot of line.dots; track $index) {
            <circle [attr.cx]="dot.x" [attr.cy]="dot.y" r="3" [attr.fill]="line.color" />
          }
        }
        @for (col of columns(); track col.i) {
          <rect [attr.x]="col.x" [attr.y]="pad.top" [attr.width]="col.w" [attr.height]="height() - pad.top - pad.bottom" fill="transparent">
            <title>{{ col.tip }}</title>
          </rect>
        }
      </svg>
      @if (series().length > 1 || legend()) {
        <figcaption class="legend">
          @for (s of series(); track s.name) {
            <span class="key"><i [style.background]="s.color"></i>{{ s.name }}</span>
          }
        </figcaption>
      }
      <table class="sr-only">
        <caption>{{ ariaLabel() }}</caption>
        <thead>
          <tr>
            <th>Date</th>
            @for (s of series(); track s.name) {
              <th>{{ s.name }}</th>
            }
          </tr>
        </thead>
        <tbody>
          @for (label of labels(); track $index) {
            <tr>
              <td>{{ label }}</td>
              @for (s of series(); track s.name) {
                <td>{{ s.values[$index] ?? 'no data' }}</td>
              }
            </tr>
          }
        </tbody>
      </table>
    </figure>
  `,
  styles: `
    :host { display: block; min-width: 0; }
    .chart { margin: 0; }
    svg { display: block; max-width: 100%; overflow: visible; }
    .grid { stroke: var(--od-border); stroke-width: 1; }
    .axis { fill: var(--od-text-3); font-size: 11px; font-variant-numeric: tabular-nums; }
    .legend { display: flex; flex-wrap: wrap; gap: 6px 16px; margin-top: 8px; font-size: 12.5px; color: var(--od-text-2); }
    .key { display: inline-flex; align-items: center; gap: 6px; }
    .key i { width: 10px; height: 10px; border-radius: 3px; display: inline-block; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LineChartComponent {
  readonly labels = input.required<string[]>();
  readonly series = input.required<LineSeries[]>();
  readonly height = input(220);
  /** Fixed upper bound of the y axis (for example 100 for percentages); otherwise derived from the data. */
  readonly yMax = input<number | null>(null);
  readonly unit = input('');
  readonly legend = input(false);
  readonly ariaLabel = input('Line chart');

  protected readonly pad = PAD;
  protected readonly width = signal(640);

  constructor() {
    const host = inject<ElementRef<HTMLElement>>(ElementRef);
    afterNextRender(() => {
      const measure = () => this.width.set(Math.max(240, Math.floor(host.nativeElement.clientWidth || 640)));
      measure();
      if (typeof ResizeObserver !== 'undefined') {
        new ResizeObserver(measure).observe(host.nativeElement);
      }
    });
  }

  private readonly max = computed(() => {
    const fixed = this.yMax();
    if (fixed) {
      return fixed;
    }
    const peak = Math.max(0, ...this.series().flatMap((s) => s.values.filter((v): v is number => v !== null)));
    return niceMax(peak);
  });

  private x(index: number): number {
    const count = this.labels().length;
    const inner = this.width() - PAD.left - PAD.right;
    return PAD.left + (count <= 1 ? inner / 2 : (inner * index) / (count - 1));
  }

  private y(value: number): number {
    const inner = this.height() - PAD.top - PAD.bottom;
    return PAD.top + inner * (1 - Math.min(value, this.max()) / this.max());
  }

  protected readonly ticks = computed(() =>
    [0, 0.25, 0.5, 0.75, 1].map((fraction) => ({
      y: this.y(this.max() * fraction),
      label: `${formatTick(this.max() * fraction)}${this.unit()}`,
    })),
  );

  protected readonly xLabels = computed(() => {
    const count = this.labels().length;
    const slots = Math.max(2, Math.floor((this.width() - PAD.left - PAD.right) / 64));
    const step = Math.max(1, Math.ceil(count / slots));
    const result: Array<{ i: number; x: number; text: string }> = [];
    for (let i = 0; i < count; i += step) {
      result.push({ i, x: this.x(i), text: shortDate(this.labels()[i]) });
    }
    return result;
  });

  protected readonly lines = computed(() =>
    this.series().map((s) => {
      const segments: string[] = [];
      const dots: Array<{ x: number; y: number }> = [];
      let run: Array<{ x: number; y: number }> = [];
      const flush = () => {
        if (run.length === 1) {
          dots.push(run[0]);
        } else if (run.length > 1) {
          segments.push(run.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x.toFixed(1)} ${p.y.toFixed(1)}`).join(' '));
        }
        run = [];
      };
      s.values.forEach((value, i) => {
        if (value === null || value === undefined) {
          flush();
        } else {
          run.push({ x: this.x(i), y: this.y(value) });
        }
      });
      flush();
      return { name: s.name, color: s.color, segments, dots };
    }),
  );

  protected readonly columns = computed(() => {
    const count = this.labels().length;
    const inner = this.width() - PAD.left - PAD.right;
    const w = count <= 1 ? inner : inner / (count - 1);
    return this.labels().map((label, i) => ({
      i,
      x: this.x(i) - w / 2,
      w,
      tip: `${shortDate(label)}: ${this.series()
        .map((s) => `${s.name} ${s.values[i] === null || s.values[i] === undefined ? 'no data' : s.values[i] + this.unit()}`)
        .join(', ')}`,
    }));
  });
}

function niceMax(value: number): number {
  if (value <= 0) {
    return 4;
  }
  const magnitude = 10 ** Math.floor(Math.log10(value));
  for (const factor of [1, 2, 4, 5, 8, 10]) {
    if (factor * magnitude >= value) {
      return factor * magnitude;
    }
  }
  return 10 * magnitude;
}

function formatTick(value: number): string {
  return Number.isInteger(value) ? String(value) : value.toFixed(1);
}

/** "2026-11-12" becomes "12 Nov" (the date is a calendar day, so no time zone conversion). */
function shortDate(label: string): string {
  const date = new Date(`${label}T00:00:00Z`);
  return Number.isNaN(date.getTime()) ? label : date.toLocaleDateString(undefined, { day: 'numeric', month: 'short', timeZone: 'UTC' });
}
