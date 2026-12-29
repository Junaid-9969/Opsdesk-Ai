import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AppNotification } from '../api/api.models';
import { NotificationsApi } from '../api/notifications.api';

/** The unread counter and the latest notifications shown in the bell; kept fresh by RealtimeService or by polling. */
@Injectable({ providedIn: 'root' })
export class NotificationsStore {
  private readonly api = inject(NotificationsApi);

  readonly unread = signal(0);
  readonly latest = signal<AppNotification[]>([]);

  async refresh(): Promise<void> {
    try {
      const [count, page] = await Promise.all([
        firstValueFrom(this.api.unreadCount()),
        firstValueFrom(this.api.list({ page: 0, size: 8 })),
      ]);
      this.unread.set(count.count);
      this.latest.set(page.content);
    } catch {
      /* the bell is a convenience: a failed refresh leaves the previous values */
    }
  }

  /** A notification pushed over the WebSocket. */
  apply(notification: AppNotification, unread: number): void {
    this.latest.update((list) => [notification, ...list.filter((n) => n.id !== notification.id)].slice(0, 8));
    this.unread.set(unread);
  }

  async markRead(notification: AppNotification): Promise<void> {
    if (notification.read) {
      return;
    }
    await firstValueFrom(this.api.markRead(notification.id));
    this.latest.update((list) => list.map((n) => (n.id === notification.id ? { ...n, read: true } : n)));
    this.unread.update((n) => Math.max(0, n - 1));
  }

  async markAllRead(): Promise<void> {
    await firstValueFrom(this.api.markAllRead());
    this.latest.update((list) => list.map((n) => ({ ...n, read: true })));
    this.unread.set(0);
  }

  reset(): void {
    this.unread.set(0);
    this.latest.set([]);
  }
}
