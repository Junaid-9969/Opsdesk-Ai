import { Injectable, inject, signal } from '@angular/core';
import { Subject } from 'rxjs';
import { WsMessage, Uuid } from '../api/api.models';
import { ToastService } from '../ui/toast.service';
import { NotificationsStore } from './notifications.store';

export interface TicketUpdate {
  ticketId: Uuid;
  ticketNumber: string;
  change: Extract<WsMessage, { type: 'ticket.updated' }>['change'];
}

/**
 * Receives pushes from the server (new notifications, changed tickets) over one WebSocket. The server only sends; the
 * browser never transmits data on it. If the connection drops it reconnects with growing delays, and while it is down the
 * shell falls back to polling the unread counter, so the app is correct (just less instant) without WebSockets.
 */
@Injectable({ providedIn: 'root' })
export class RealtimeService {
  private readonly notifications = inject(NotificationsStore);
  private readonly toast = inject(ToastService);
  private readonly updates = new Subject<TicketUpdate>();

  readonly connected = signal(false);
  readonly ticketUpdates$ = this.updates.asObservable();

  private socket: WebSocket | null = null;
  private wanted = false;
  private attempt = 0;
  private timer: ReturnType<typeof setTimeout> | null = null;

  start(path: string): void {
    this.wanted = true;
    this.open(path);
  }

  stop(): void {
    this.wanted = false;
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
    this.socket?.close(1000);
    this.socket = null;
    this.connected.set(false);
  }

  private open(path: string): void {
    if (this.socket || typeof WebSocket === 'undefined') {
      return;
    }
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
    const socket = new WebSocket(`${scheme}://${location.host}${path}`);
    this.socket = socket;

    socket.onopen = () => {
      this.attempt = 0;
      this.connected.set(true);
      void this.notifications.refresh();
    };
    socket.onmessage = (event: MessageEvent<string>) => this.handle(event.data);
    socket.onclose = () => {
      this.socket = null;
      this.connected.set(false);
      if (this.wanted) {
        const delay = Math.min(30_000, 1000 * 2 ** Math.min(this.attempt++, 5));
        this.timer = setTimeout(() => this.open(path), delay);
      }
    };
    socket.onerror = () => socket.close();
  }

  private handle(raw: string): void {
    let message: WsMessage;
    try {
      message = JSON.parse(raw) as WsMessage;
    } catch {
      return;
    }
    if (message.type === 'notification') {
      this.notifications.apply(message.notification, message.unreadCount);
      this.toast.info(message.notification.title);
    } else if (message.type === 'ticket.updated') {
      this.updates.next({ ticketId: message.ticketId, ticketNumber: message.ticketNumber, change: message.change });
    }
  }
}
