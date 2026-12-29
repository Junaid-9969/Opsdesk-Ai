import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { firstValueFrom } from 'rxjs';
import { NotificationSetting } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { loadedOnce } from '../../core/util/loaded';
import { NOTIFICATION_LABELS } from '../../shared/labels';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

@Component({
  selector: 'od-notification-rules-page',
  imports: [MatSlideToggleModule, PageHeaderComponent, ErrorStateComponent, LoadingComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Notification rules" subtitle="Which events notify people in the app and by e-mail." />

      @if (system.data(); as s) {
        @if (s.email.mode === 'LOG_ONLY') {
          <div class="note" role="note">No SMTP server is configured, so e-mail notifications are only written to the server log and nobody receives them. Set the <code>OPSDESK_MAIL_*</code> variables to send real e-mail (see the deployment guide).</div>
        }
      }

      @if (view.loading()) {
        <od-loading [count]="5" [height]="48" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as list) {
        <div class="od-table-wrap">
          <table class="od-table">
            <caption class="sr-only">Notification rules</caption>
            <thead><tr><th scope="col">Event</th><th scope="col">In the app</th><th scope="col">By e-mail</th></tr></thead>
            <tbody>
              @for (s of list; track s.eventType) {
                <tr>
                  <td>{{ label(s.eventType) }}</td>
                  <td><mat-slide-toggle [checked]="s.inAppEnabled" [disabled]="busy() === s.eventType" (change)="toggle(s, 'inAppEnabled', $event.checked)" [attr.aria-label]="'In-app notification for ' + label(s.eventType)" /></td>
                  <td><mat-slide-toggle [checked]="s.emailEnabled" [disabled]="busy() === s.eventType" (change)="toggle(s, 'emailEnabled', $event.checked)" [attr.aria-label]="'E-mail notification for ' + label(s.eventType)" /></td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </div>
  `,
  styles: `.note { padding: 12px 16px; border-radius: 12px; background: var(--od-warning-bg); color: var(--od-warning); } code { font-family: ui-monospace, Menlo, Consolas, monospace; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotificationRulesPageComponent {
  private readonly api = inject(AdminApi);
  private readonly toast = inject(ToastService);
  protected readonly view = loadedOnce(() => this.api.notificationSettings());
  protected readonly system = loadedOnce(() => this.api.systemStatus());
  protected readonly busy = signal<string | null>(null);
  protected readonly label = (type: NotificationSetting['eventType']): string => NOTIFICATION_LABELS[type];

  protected async toggle(setting: NotificationSetting, field: 'inAppEnabled' | 'emailEnabled', checked: boolean): Promise<void> {
    this.busy.set(setting.eventType);
    try {
      await firstValueFrom(this.api.updateNotificationSetting({ ...setting, [field]: checked }));
      this.toast.success('Saved');
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.busy.set(null);
      this.view.reload();
    }
  }
}
