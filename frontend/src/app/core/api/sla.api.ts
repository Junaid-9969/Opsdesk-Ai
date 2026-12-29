import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  BusinessCalendar,
  BusinessCalendarUpsertRequest,
  SlaPolicy,
  SlaPolicyUpsertRequest,
  Uuid,
} from './api.models';
import { API_BASE } from './http';

@Injectable({ providedIn: 'root' })
export class SlaApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE}/sla`;

  policies(): Observable<SlaPolicy[]> {
    return this.http.get<SlaPolicy[]>(`${this.base}/policies`);
  }

  createPolicy(request: SlaPolicyUpsertRequest): Observable<SlaPolicy> {
    return this.http.post<SlaPolicy>(`${this.base}/policies`, request);
  }

  updatePolicy(id: Uuid, request: SlaPolicyUpsertRequest): Observable<SlaPolicy> {
    return this.http.put<SlaPolicy>(`${this.base}/policies/${id}`, request);
  }

  calendars(): Observable<BusinessCalendar[]> {
    return this.http.get<BusinessCalendar[]>(`${this.base}/calendars`);
  }

  createCalendar(request: BusinessCalendarUpsertRequest): Observable<BusinessCalendar> {
    return this.http.post<BusinessCalendar>(`${this.base}/calendars`, request);
  }

  updateCalendar(id: Uuid, request: BusinessCalendarUpsertRequest): Observable<BusinessCalendar> {
    return this.http.put<BusinessCalendar>(`${this.base}/calendars/${id}`, request);
  }
}
