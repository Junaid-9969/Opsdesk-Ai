import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** A Material Symbols icon (self-hosted font). Decorative: put the meaning in text or an aria-label on the parent. */
@Component({
  selector: 'od-icon',
  template: '<span class="od-icon" aria-hidden="true" [style.font-size.px]="size()">{{ name() }}</span>',
  styles: ':host { display: inline-flex; align-items: center; justify-content: center; }',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class IconComponent {
  readonly name = input.required<string>();
  readonly size = input(20);
}
