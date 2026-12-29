import { Directive, ElementRef, afterEveryRender, inject, input } from '@angular/core';

/**
 * Keeps a native <select> showing the bound value, also when its <option>s are created by @for or arrive later
 * (categories loaded from the server, say). A plain [value] binding on a <select> is applied before such options
 * exist, so the browser falls back to the first option and the filter looks unset while it is active.
 *
 * Use it exactly like the property binding: <select [value]="status()" (change)="...">. The component must import it;
 * a spec checks that every template with a <select> does.
 */
@Directive({ selector: 'select[value]' })
export class SelectValueDirective {
  readonly value = input<string | number | null | undefined>();
  private readonly select = inject<ElementRef<HTMLSelectElement>>(ElementRef).nativeElement;

  constructor() {
    afterEveryRender(() => {
      const wanted = String(this.value() ?? '');
      if (this.select.value !== wanted) {
        this.select.value = wanted;
      }
    });
  }
}
