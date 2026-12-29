import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, effect, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { MatBadgeModule } from '@angular/material/badge';
import { MatButtonModule } from '@angular/material/button';
import { MatMenuModule } from '@angular/material/menu';
import { AppNotification } from '../core/api/api.models';
import { AuthStore } from '../core/auth/auth.store';
import { AppConfigStore } from '../core/config/app-config.store';
import { NotificationsStore } from '../core/realtime/notifications.store';
import { RealtimeService } from '../core/realtime/realtime.service';
import { ThemePreference, ThemeService } from '../core/theme/theme.service';
import { IconComponent } from '../shared/ui/icon';
import { RelativeTimePipe } from '../shared/pipes';
import { NAV } from './nav';

@Component({
  selector: 'od-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatButtonModule, MatMenuModule, MatBadgeModule, IconComponent, RelativeTimePipe],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ShellComponent implements OnInit {
  protected readonly auth = inject(AuthStore);
  protected readonly notifications = inject(NotificationsStore);
  protected readonly theme = inject(ThemeService);
  private readonly config = inject(AppConfigStore);
  private readonly realtime = inject(RealtimeService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly navOpen = signal(false);
  protected readonly groups = computed(() =>
    NAV.map((group) => ({
      label: group.label,
      items: group.items.filter((item) => !item.any || this.auth.hasAny(...item.any)),
    })).filter((group) => group.items.length > 0),
  );
  protected readonly canCreate = computed(() => this.auth.has('TICKET_CREATE'));
  protected readonly themeIcon = computed(() => (this.theme.effective() === 'dark' ? 'dark_mode' : 'light_mode'));
  protected readonly themes: Array<{ value: ThemePreference; label: string; icon: string }> = [
    { value: 'system', label: 'Match system', icon: 'brightness_auto' },
    { value: 'light', label: 'Light', icon: 'light_mode' },
    { value: 'dark', label: 'Dark', icon: 'dark_mode' },
  ];
  protected readonly bellLabel = computed(() => {
    const n = this.notifications.unread();
    return n === 0 ? 'Notifications' : `Notifications, ${n} unread`;
  });

  constructor() {
    // close the mobile drawer after every navigation
    const sub = this.router.events.subscribe(() => this.navOpen.set(false));
    this.destroyRef.onDestroy(() => sub.unsubscribe());
    effect(() => {
      if (!this.auth.isAuthenticated()) {
        this.realtime.stop();
        this.notifications.reset();
      }
    });
  }

  async ngOnInit(): Promise<void> {
    const config = await this.config.load();
    void this.notifications.refresh();
    this.realtime.start(config?.websocketPath ?? '/api/v1/ws');
    // without a live socket the counter is refreshed by polling, so it is never silently stale
    const timer = setInterval(() => {
      if (!this.realtime.connected() && document.visibilityState === 'visible') {
        void this.notifications.refresh();
      }
    }, 60_000);
    this.destroyRef.onDestroy(() => {
      clearInterval(timer);
      this.realtime.stop();
    });
  }

  protected async open(notification: AppNotification): Promise<void> {
    try {
      await this.notifications.markRead(notification);
    } catch {
      /* navigating matters more than the read marker */
    }
    if (notification.ticketId) {
      await this.router.navigate(['/tickets', notification.ticketId]);
    } else {
      await this.router.navigate(['/notifications']);
    }
  }

  protected async markAll(): Promise<void> {
    await this.notifications.markAllRead();
  }

  protected async signOut(): Promise<void> {
    this.realtime.stop();
    try {
      await this.auth.logout();
    } finally {
      this.notifications.reset();
      await this.router.navigate(['/login']);
    }
  }
}
