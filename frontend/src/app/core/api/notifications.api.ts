import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AppNotification, Page, UnreadCount, Uuid } from './api.models';
import { API_BASE, toParams } from './http';

@Injectable({ providedIn: 'root' })
export class NotificationsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE}/notifications`;

  list(params: { unreadOnly?: boolean; page?: number; size?: number }): Observable<Page<AppNotification>> {
    return this.http.get<Page<AppNotification>>(this.base, { params: toParams(params) });
  }

  unreadCount(): Observable<UnreadCount> {
    return this.http.get<UnreadCount>(`${this.base}/unread-count`);
  }

  markRead(id: Uuid): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/read`, {});
  }

  markAllRead(): Observable<void> {
    return this.http.post<void>(`${this.base}/read-all`, {});
  }
}
