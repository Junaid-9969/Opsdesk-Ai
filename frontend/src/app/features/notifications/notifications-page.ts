import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { AppNotification, NotificationType } from '../../core/api/api.models';
import { NotificationsApi } from '../../core/api/notifications.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { NotificationsStore } from '../../core/realtime/notifications.store';
import { ToastService } from '../../core/ui/toast.service';
import { loaded } from '../../core/util/loaded';
import { NOTIFICATION_LABELS } from '../../shared/labels';
import { RelativeTimePipe } from '../../shared/pipes';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

const ICONS: Record<NotificationType, string> = {
  TICKET_CREATED: 'add_circle',
  TICKET_ASSIGNED: 'person_add',
  TICKET_REASSIGNED: 'swap_horiz',
  COMMENT_ADDED: 'chat_bubble',
  AGENT_RESPONSE: 'reply',
  STATUS_CHANGED: 'sync_alt',
  SLA_WARNING: 'warning',
  SLA_BREACHED: 'error',
  TICKET_RESOLVED: 'task_alt',
  TICKET_REOPENED: 'replay',
};

@Component({
  selector: 'od-notifications-page',
  imports: [MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent, RelativeTimePipe],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Notifications" subtitle="What happened on the tickets you are involved in.">
        <label class="check"><input type="checkbox" [checked]="unreadOnly()" (change)="setUnreadOnly($any($event.target).checked)" /> Unread only</label>
        <button mat-stroked-button type="button" [disabled]="store.unread() === 0" (click)="markAll()">Mark all as read</button>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="5" [height]="64" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as page) {
        @if (page.content.length === 0) {
          <div class="od-card"><od-empty icon="notifications_off" [title]="unreadOnly() ? 'Nothing unread' : 'No notifications yet'" message="You will be told here when a ticket of yours changes." /></div>
        } @else {
          <ul class="list od-card">
            @for (n of page.content; track n.id) {
              <li>
                <button type="button" class="item" [class.unread]="!n.read" (click)="open(n)">
                  <span class="ico" aria-hidden="true"><od-icon [name]="icon(n.type)" [size]="20" /></span>
                  <span class="text">
                    <span class="title">{{ n.title }}</span>
                    <span class="body od-muted">{{ n.body }}</span>
                    <span class="meta od-muted od-small">{{ typeLabel(n.type) }} · <span [title]="n.createdAt">{{ n.createdAt | relTime }}</span></span>
                  </span>
                  @if (!n.read) {
                    <span class="dot" role="img" aria-label="Unread"></span>
                  }
                </button>
              </li>
            }
          </ul>
          <nav class="pager" aria-label="Pagination">
            <span class="od-muted">{{ page.totalElements }} in total</span>
            <span class="od-spacer"></span>
            <button mat-stroked-button type="button" [disabled]="page.page === 0" (click)="pageNumber.set(page.page - 1)">Previous</button>
            <span class="od-small">Page {{ page.page + 1 }} of {{ page.totalPages }}</span>
            <button mat-stroked-button type="button" [disabled]="page.page + 1 >= page.totalPages" (click)="pageNumber.set(page.page + 1)">Next</button>
          </nav>
        }
      }
    </div>
  `,
  styles: `
    .check { display: flex; gap: 6px; align-items: center; font-size: 13px; }
    .list { list-style: none; margin: 0; padding: 4px; }
    li + li { border-top: 1px solid var(--od-border); }
    .item { all: unset; box-sizing: border-box; display: flex; gap: 14px; align-items: flex-start; width: 100%; padding: 12px 12px; border-radius: 10px; cursor: pointer; }
    .item:hover, .item:focus-visible { background: var(--od-surface-2); }
    .item:focus-visible { outline: 2px solid var(--od-primary); }
    .ico { flex: none; width: 36px; height: 36px; border-radius: 50%; display: grid; place-items: center; background: var(--od-surface-3); color: var(--od-text-2); }
    .unread .ico { background: var(--od-primary-soft); color: var(--od-primary); }
    .text { display: flex; flex-direction: column; gap: 2px; min-width: 0; flex: 1; }
    .title { font-weight: 600; } .unread .title { color: var(--od-text); }
    .body { overflow-wrap: anywhere; }
    .dot { flex: none; width: 10px; height: 10px; border-radius: 50%; background: var(--od-primary); margin-top: 6px; }
    .pager { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotificationsPageComponent {
  private readonly api = inject(NotificationsApi);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  protected readonly store = inject(NotificationsStore);

  protected readonly unreadOnly = signal(false);
  protected readonly pageNumber = signal(0);
  protected readonly view = loaded(
    () => ({ unreadOnly: this.unreadOnly(), page: this.pageNumber() }),
    (p) => this.api.list({ unreadOnly: p.unreadOnly, page: p.page, size: 20 }),
  );
  protected readonly typeLabel = (type: NotificationType): string => NOTIFICATION_LABELS[type];
  protected readonly icon = (type: NotificationType): string => ICONS[type] ?? 'notifications';
  protected readonly hasItems = computed(() => (this.view.data()?.content.length ?? 0) > 0);

  constructor() {
    // a push arrived while this page is open (the newest notification changed): show it in the list as well
    let newest: string | null | undefined;
    effect(() => {
      const first = this.store.latest()[0]?.id ?? null;
      if (newest !== undefined && first !== newest) {
        untracked(() => this.view.reload());
      }
      newest = first;
    });
  }

  protected setUnreadOnly(value: boolean): void {
    this.unreadOnly.set(value);
    this.pageNumber.set(0);
  }

  protected async open(n: AppNotification): Promise<void> {
    try {
      await this.store.markRead(n);
    } catch {
      /* opening the ticket matters more than the read marker */
    }
    if (n.ticketId) {
      await this.router.navigate(['/tickets', n.ticketId]);
    } else {
      this.view.reload();
    }
  }

  protected async markAll(): Promise<void> {
    try {
      await this.store.markAllRead();
      this.view.reload();
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    }
  }
}
