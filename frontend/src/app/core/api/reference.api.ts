import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { Category, Team, TeamMember, TeamRef, TicketType, Uuid } from './api.models';
import { API_BASE, toParams } from './http';

/** Lists that fill drop-downs: categories and teams the caller may see. */
@Injectable({ providedIn: 'root' })
export class ReferenceApi {
  private readonly http = inject(HttpClient);

  categories(ticketType?: TicketType): Observable<Category[]> {
    return this.http.get<Category[]>(`${API_BASE}/categories`, { params: toParams({ ticketType }) });
  }

  teams(): Observable<Team[]> {
    return this.http.get<Team[]>(`${API_BASE}/teams`);
  }

  teamDirectory(): Observable<TeamRef[]> {
    return this.http.get<TeamRef[]>(`${API_BASE}/teams/directory`);
  }

  teamMembers(teamId: Uuid): Observable<TeamMember[]> {
    return this.http.get<TeamMember[]>(`${API_BASE}/teams/${teamId}/members`);
  }
}
