import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { EmptyStateComponent } from '../../shared/ui/states';

@Component({
  selector: 'od-forbidden',
  imports: [RouterLink, MatButtonModule, EmptyStateComponent],
  template: `
    <div class="od-page">
      <od-empty icon="lock" title="You do not have access to this page" message="Your role does not include this area. If you need it, ask an administrator.">
        <a mat-flat-button routerLink="/dashboard">Back to dashboard</a>
      </od-empty>
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ForbiddenComponent {}
