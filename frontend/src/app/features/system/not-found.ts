import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { EmptyStateComponent } from '../../shared/ui/states';

@Component({
  selector: 'od-not-found',
  imports: [RouterLink, MatButtonModule, EmptyStateComponent],
  template: `
    <div class="od-page">
      <od-empty icon="search_off" title="Page not found" message="The address may be mistyped, or the page has moved.">
        <a mat-flat-button routerLink="/dashboard">Back to dashboard</a>
      </od-empty>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotFoundComponent {}
