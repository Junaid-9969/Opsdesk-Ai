import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IconComponent } from './icon';

/** Title row of a page: optional back link, title, subtitle and (projected) actions on the right. */
@Component({
  selector: 'od-page-header',
  imports: [RouterLink, IconComponent],
  template: `
    <header class="head">
      <div class="titles">
        @if (back()) {
          <a class="back" [routerLink]="back()"><od-icon name="arrow_back" [size]="16" />{{ backLabel() }}</a>
        }
        <h1>{{ title() }}</h1>
        @if (subtitle()) {
          <p class="od-muted">{{ subtitle() }}</p>
        }
      </div>
      <div class="actions"><ng-content /></div>
    </header>
  `,
  styles: `
    .head { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 12px 16px; margin-bottom: 20px; }
    .titles { flex: 1 1 320px; min-width: 0; display: flex; flex-direction: column; gap: 4px; }
    .back { display: inline-flex; align-items: center; gap: 4px; font-size: 13px; color: var(--od-text-3); }
    .actions { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PageHeaderComponent {
  readonly title = input.required<string>();
  readonly subtitle = input<string>('');
  readonly back = input<string | null>(null);
  readonly backLabel = input('Back');
}
