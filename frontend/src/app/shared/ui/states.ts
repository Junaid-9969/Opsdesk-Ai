import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { IconComponent } from './icon';

/** Nothing to show yet: says why and (through projected content) what to do next. */
@Component({
  selector: 'od-empty',
  imports: [IconComponent],
  template: `
    <div class="empty">
      <od-icon [name]="icon()" [size]="36" />
      <h3>{{ title() }}</h3>
      @if (message()) {
        <p class="od-muted">{{ message() }}</p>
      }
      <div class="cta"><ng-content /></div>
    </div>
  `,
  styles: `
    .empty { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 40px 16px; text-align: center; color: var(--od-text-3); }
    h3 { color: var(--od-text); margin-top: 4px; }
    p { max-width: 420px; }
    .cta { margin-top: 8px; display: flex; gap: 8px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EmptyStateComponent {
  readonly icon = input('inbox');
  readonly title = input.required<string>();
  readonly message = input('');
}

/** A failed load: a plain-language message and a retry button. */
@Component({
  selector: 'od-error-state',
  imports: [IconComponent, MatButtonModule],
  template: `
    <div class="error" role="alert">
      <od-icon name="error" [size]="32" />
      <h3>{{ title() }}</h3>
      <p class="od-muted">{{ message() }}</p>
      @if (retryable()) {
        <button mat-stroked-button type="button" (click)="retry.emit()">Try again</button>
      }
    </div>
  `,
  styles: `
    .error { display: flex; flex-direction: column; align-items: center; gap: 6px; padding: 36px 16px; text-align: center; color: var(--od-danger); }
    h3 { color: var(--od-text); }
    p { max-width: 460px; margin-bottom: 8px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ErrorStateComponent {
  readonly title = input('Something went wrong');
  readonly message = input.required<string>();
  readonly retryable = input(true);
  readonly retry = output<void>();
}

/** Skeleton placeholder while data loads. */
@Component({
  selector: 'od-loading',
  template: `
    <div class="loading" role="status" aria-label="Loading">
      @for (line of lines(); track $index) {
        <div class="od-skeleton" [style.height.px]="height()"></div>
      }
    </div>
  `,
  styles: `
    .loading { display: flex; flex-direction: column; gap: 10px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoadingComponent {
  readonly count = input(4);
  readonly height = input(40);
  protected lines(): number[] {
    return Array.from({ length: this.count() });
  }
}
