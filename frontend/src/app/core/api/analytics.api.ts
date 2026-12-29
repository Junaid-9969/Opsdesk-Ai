import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AdminDashboard,
  AgentDashboard,
  AuditorDashboard,
  EmployeeDashboard,
  IsoDate,
  RecurringInsights,
  TeamAnalytics,
  Uuid,
} from './api.models';
import { API_BASE, toParams } from './http';

@Injectable({ providedIn: 'root' })
export class AnalyticsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE}/analytics`;

  employee(): Observable<EmployeeDashboard> {
    return this.http.get<EmployeeDashboard>(`${this.base}/employee`);
  }

  agent(): Observable<AgentDashboard> {
    return this.http.get<AgentDashboard>(`${this.base}/agent`);
  }

  team(teamId: Uuid | null, days: number): Observable<TeamAnalytics> {
    return this.http.get<TeamAnalytics>(`${this.base}/team`, { params: toParams({ teamId, days }) });
  }

  admin(days: number): Observable<AdminDashboard> {
    return this.http.get<AdminDashboard>(`${this.base}/admin`, { params: toParams({ days }) });
  }

  auditor(): Observable<AuditorDashboard> {
    return this.http.get<AuditorDashboard>(`${this.base}/auditor`);
  }

  insights(teamId: Uuid | null, days: number): Observable<RecurringInsights> {
    return this.http.get<RecurringInsights>(`${API_BASE}/ai/insights/recurring`, { params: toParams({ teamId, days }) });
  }

  ticketReport(from: IsoDate, to: IsoDate, teamId: Uuid | null): Observable<HttpResponse<Blob>> {
    return this.http.get(`${API_BASE}/reports/tickets.csv`, {
      params: toParams({ from, to, teamId }),
      responseType: 'blob',
      observe: 'response',
    });
  }
}
