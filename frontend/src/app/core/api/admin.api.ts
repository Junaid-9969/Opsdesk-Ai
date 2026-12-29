import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AdminUser,
  AiAdminConfig,
  AiAdminConfigUpdate,
  AiStatus,
  AppSetting,
  AuditEvent,
  AuditSearchParams,
  Category,
  CategoryUpsertRequest,
  CreateUserRequest,
  NotificationSetting,
  Page,
  Role,
  SystemStatus,
  Team,
  TeamMember,
  TeamMembersUpdateRequest,
  TeamUpsertRequest,
  UpdateUserRequest,
  UserStatus,
  Uuid,
} from './api.models';
import { API_BASE, toParams } from './http';

/** Administration endpoints: users, teams, categories, settings, AI switches, audit trail, system status. */
@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);

  users(params: { q?: string; role?: Role; status?: UserStatus; page?: number; size?: number }): Observable<Page<AdminUser>> {
    return this.http.get<Page<AdminUser>>(`${API_BASE}/admin/users`, { params: toParams(params) });
  }

  createUser(request: CreateUserRequest): Observable<AdminUser> {
    return this.http.post<AdminUser>(`${API_BASE}/admin/users`, request);
  }

  updateUser(id: Uuid, request: UpdateUserRequest): Observable<AdminUser> {
    return this.http.put<AdminUser>(`${API_BASE}/admin/users/${id}`, request);
  }

  resetPassword(id: Uuid, temporaryPassword: string): Observable<void> {
    return this.http.post<void>(`${API_BASE}/admin/users/${id}/reset-password`, { temporaryPassword });
  }

  createTeam(request: TeamUpsertRequest): Observable<Team> {
    return this.http.post<Team>(`${API_BASE}/teams`, request);
  }

  updateTeam(id: Uuid, request: TeamUpsertRequest): Observable<Team> {
    return this.http.put<Team>(`${API_BASE}/teams/${id}`, request);
  }

  setTeamMembers(id: Uuid, request: TeamMembersUpdateRequest): Observable<TeamMember[]> {
    return this.http.put<TeamMember[]>(`${API_BASE}/teams/${id}/members`, request);
  }

  categories(): Observable<Category[]> {
    return this.http.get<Category[]>(`${API_BASE}/admin/categories`);
  }

  createCategory(request: CategoryUpsertRequest): Observable<Category> {
    return this.http.post<Category>(`${API_BASE}/admin/categories`, request);
  }

  updateCategory(id: Uuid, request: CategoryUpsertRequest): Observable<Category> {
    return this.http.put<Category>(`${API_BASE}/admin/categories/${id}`, request);
  }

  settings(): Observable<AppSetting[]> {
    return this.http.get<AppSetting[]>(`${API_BASE}/admin/settings`);
  }

  updateSetting(key: string, value: string): Observable<AppSetting> {
    return this.http.put<AppSetting>(`${API_BASE}/admin/settings/${encodeURIComponent(key)}`, { value });
  }

  notificationSettings(): Observable<NotificationSetting[]> {
    return this.http.get<NotificationSetting[]>(`${API_BASE}/admin/notification-settings`);
  }

  updateNotificationSetting(setting: NotificationSetting): Observable<NotificationSetting> {
    return this.http.put<NotificationSetting>(`${API_BASE}/admin/notification-settings/${setting.eventType}`, setting);
  }

  systemStatus(): Observable<SystemStatus> {
    return this.http.get<SystemStatus>(`${API_BASE}/admin/system/status`);
  }

  aiStatus(): Observable<AiStatus> {
    return this.http.get<AiStatus>(`${API_BASE}/ai/status`);
  }

  aiConfig(): Observable<AiAdminConfig> {
    return this.http.get<AiAdminConfig>(`${API_BASE}/admin/ai/config`);
  }

  updateAiConfig(request: AiAdminConfigUpdate): Observable<AiAdminConfig> {
    return this.http.put<AiAdminConfig>(`${API_BASE}/admin/ai/config`, request);
  }

  auditEvents(params: AuditSearchParams): Observable<Page<AuditEvent>> {
    return this.http.get<Page<AuditEvent>>(`${API_BASE}/audit/events`, { params: toParams(params) });
  }

  exportAudit(params: AuditSearchParams): Observable<HttpResponse<Blob>> {
    return this.http.get(`${API_BASE}/audit/events/export.csv`, {
      params: toParams({ ...params, page: undefined, size: undefined }),
      responseType: 'blob',
      observe: 'response',
    });
  }
}
