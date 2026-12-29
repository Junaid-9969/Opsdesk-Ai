import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { AdminApi } from '../../core/api/admin.api';
import { loadedOnce } from '../../core/util/loaded';
import { fullDateTime } from '../../shared/dates';
import { labelize } from '../../shared/labels';
import { relativeTime } from '../../shared/pipes';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

@Component({
  selector: 'od-system-status-page',
  imports: [MatButtonModule, PageHeaderComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="System status" subtitle="What this server is doing right now. Nothing here exposes a secret.">
        <button mat-stroked-button type="button" [disabled]="view.busy()" (click)="view.reload()"><od-icon name="refresh" [size]="18" /> Refresh</button>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="4" [height]="72" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as s) {
        <div class="od-grid" style="--min: 300px">
          <section class="od-card" aria-labelledby="app-h">
            <h2 id="app-h">Application</h2>
            <dl class="facts">
              <div><dt>Name</dt><dd>{{ s.app.name }}</dd></div>
              <div><dt>Version</dt><dd>{{ s.app.version }}</dd></div>
              <div><dt>Environment</dt><dd>{{ s.app.environment }}</dd></div>
              <div><dt>Checked</dt><dd>{{ when(s.checkedAt) }}</dd></div>
            </dl>
          </section>
          <section class="od-card" aria-labelledby="svc-h">
            <h2 id="svc-h">Services</h2>
            <dl class="facts">
              <div><dt>Database</dt><dd><span class="od-badge" [class.od-badge--success]="s.database.status === 'UP'" [class.od-badge--danger]="s.database.status !== 'UP'">{{ s.database.status }}</span></dd></div>
              <div><dt>AI</dt><dd><span class="od-badge" [class.od-badge--success]="s.ai.state === 'CONFIGURED'" [class.od-badge--warning]="s.ai.state !== 'CONFIGURED'">{{ label(s.ai.state) }}</span> {{ s.ai.provider ?? '' }}</dd></div>
              <div><dt>E-mail</dt><dd><span class="od-badge" [class.od-badge--success]="s.email.mode === 'SMTP'" [class.od-badge--warning]="s.email.mode !== 'SMTP'">{{ s.email.mode === 'SMTP' ? 'SMTP' : 'Log only' }}</span></dd></div>
              <div><dt>Attachments</dt><dd><span class="od-badge">{{ label(s.storage.mode) }}</span></dd></div>
              <div><dt>Live connections</dt><dd>{{ s.websocket.connectedUsers }} {{ s.websocket.connectedUsers === 1 ? 'user' : 'users' }}</dd></div>
            </dl>
          </section>
          <section class="od-card" aria-labelledby="job-h">
            <h2 id="job-h">Background jobs</h2>
            <dl class="facts">
              <div>
                <dt>SLA check</dt>
                <dd>{{ ago(s.scheduler.slaCheckLastRunAt) }}
                  @if (s.scheduler.slaCheckLastError) {
                    <div class="od-error-text">{{ s.scheduler.slaCheckLastError }}</div>
                  }
                </dd>
              </div>
              <div>
                <dt>Auto-close</dt>
                <dd>{{ ago(s.scheduler.autoCloseLastRunAt) }}
                  @if (s.scheduler.autoCloseLastError) {
                    <div class="od-error-text">{{ s.scheduler.autoCloseLastError }}</div>
                  }
                </dd>
              </div>
            </dl>
          </section>
        </div>
      }
    </div>
  `,
  styles: `
    .facts { margin: 0; display: flex; flex-direction: column; gap: 10px; }
    .facts > div { display: grid; grid-template-columns: 130px minmax(0, 1fr); gap: 8px; align-items: start; }
    dt { color: var(--od-text-3); font-size: 12.5px; padding-top: 2px; } dd { margin: 0; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SystemStatusPageComponent {
  protected readonly view = loadedOnce(() => inject(AdminApi).systemStatus());
  protected readonly label = labelize;
  protected readonly when = fullDateTime;
  protected readonly ago = (value: string | null): string => (value ? `ran ${relativeTime(value)}` : 'has not run yet');
}
