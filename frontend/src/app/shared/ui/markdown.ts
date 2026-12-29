import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { renderMarkdown } from '../markdown';

/** Renders article text. The renderer escapes everything and Angular sanitises the result once more. */
@Component({
  selector: 'od-markdown',
  template: '<div class="od-markdown" [innerHTML]="html()"></div>',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MarkdownComponent {
  readonly source = input.required<string>();
  protected readonly html = computed(() => renderMarkdown(this.source()));
}
