import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from './icon';

/** One headline number. With a link it becomes a drill-down into the matching, already filtered list. */
@Component({
  selector: 'od-stat',
  imports: [RouterLink, NgTemplateOutlet, IconComponent],
  template: `
    @if (link(); as target) {
      <a class="tile link" [class]="'tone-' + tone()" [routerLink]="target" [queryParams]="query()">
        <ng-container [ngTemplateOutlet]="body" />
      </a>
    } @else {
      <div class="tile" [class]="'tone-' + tone()">
        <ng-container [ngTemplateOutlet]="body" />
      </div>
    }
    <ng-template #body>
      <div class="top">
        <span class="label">{{ label() }}</span>
        @if (icon()) {
          <od-icon [name]="icon()" [size]="18" />
        }
      </div>
      <div class="value">{{ value() ?? '–' }}</div>
      @if (hint()) {
        <div class="hint">{{ hint() }}</div>
      }
    </ng-template>
  `,
  styles: `
    :host { display: block; min-width: 0; }
    .tile { display: flex; flex-direction: column; gap: 4px; height: 100%; padding: 14px 16px; border-radius: var(--od-radius); border: 1px solid var(--od-border); background: var(--od-surface); box-shadow: var(--od-shadow); color: inherit; }
    .link:hover { text-decoration: none; border-color: var(--od-border-strong); background: var(--od-surface-2); }
    .top { display: flex; justify-content: space-between; align-items: center; color: var(--od-text-3); }
    .label { font-size: 12.5px; font-weight: 600; }
    .value { font-size: 28px; font-weight: 650; line-height: 1.15; font-variant-numeric: tabular-nums; letter-spacing: -0.02em; }
    .hint { font-size: 12px; color: var(--od-text-3); }
    .tone-danger .value { color: var(--od-danger); }
    .tone-warning .value { color: var(--od-warning); }
    .tone-success .value { color: var(--od-success); }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatTileComponent {
  readonly label = input.required<string>();
  readonly value = input.required<string | number | null>();
  readonly hint = input('');
  readonly icon = input('');
  readonly tone = input<'neutral' | 'danger' | 'warning' | 'success'>('neutral');
  readonly link = input<string | null>(null);
  readonly query = input<Record<string, string | number | boolean>>({});
}
