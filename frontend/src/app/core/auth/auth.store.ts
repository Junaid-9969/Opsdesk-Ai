import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE } from '../api/http';
import { CurrentUser, Permission, Role } from '../api/api.models';

const ROLE_LABELS: Record<Role, string> = {
  EMPLOYEE: 'Employee',
  AGENT: 'Agent',
  TEAM_LEAD: 'Team lead',
  ADMIN: 'Administrator',
  AUDITOR: 'Auditor',
};

/** Highest first: decides which dashboard and which label a user with several roles sees. */
const ROLE_ORDER: Role[] = ['ADMIN', 'AUDITOR', 'TEAM_LEAD', 'AGENT', 'EMPLOYEE'];

/**
 * The signed-in user. The session itself lives in an HttpOnly cookie that JavaScript cannot read; this store only
 * holds the profile the server returned, to decide what to show. The server enforces every permission again.
 */
@Injectable({ providedIn: 'root' })
export class AuthStore {
  private readonly http = inject(HttpClient);
  private readonly current = signal<CurrentUser | null>(null);

  readonly user = this.current.asReadonly();
  readonly isAuthenticated = computed(() => this.current() !== null);
  readonly mustChangePassword = computed(() => this.current()?.mustChangePassword ?? false);
  /** The most senior role, used to pick the dashboard. */
  readonly primaryRole = computed<Role | null>(() => {
    const roles = this.current()?.roles ?? [];
    return ROLE_ORDER.find((r) => roles.includes(r)) ?? null;
  });
  readonly roleLabel = computed(() => {
    const role = this.primaryRole();
    return role ? ROLE_LABELS[role] : '';
  });

  /** Loads the user for an existing session, if there is one. Never rejects. */
  async restore(): Promise<void> {
    try {
      this.current.set(await firstValueFrom(this.http.get<CurrentUser>(`${API_BASE}/auth/me`)));
    } catch {
      this.current.set(null);
    }
  }

  async login(email: string, password: string): Promise<CurrentUser> {
    await firstValueFrom(this.http.get(`${API_BASE}/auth/csrf`));
    const user = await firstValueFrom(this.http.post<CurrentUser>(`${API_BASE}/auth/login`, { email, password }));
    this.current.set(user);
    return user;
  }

  async logout(): Promise<void> {
    try {
      await firstValueFrom(this.http.post(`${API_BASE}/auth/logout`, {}));
    } finally {
      this.clear();
    }
  }

  async changePassword(currentPassword: string, newPassword: string): Promise<void> {
    await firstValueFrom(this.http.post(`${API_BASE}/auth/change-password`, { currentPassword, newPassword }));
    await this.restore();
  }

  /** Forgets the profile (the session is gone or ended). */
  clear(): void {
    this.current.set(null);
  }

  markMustChangePassword(): void {
    const user = this.current();
    if (user && !user.mustChangePassword) {
      this.current.set({ ...user, mustChangePassword: true });
    }
  }

  has(permission: Permission): boolean {
    return this.current()?.permissions.includes(permission) ?? false;
  }

  hasAny(...permissions: Permission[]): boolean {
    return permissions.some((p) => this.has(p));
  }

  hasRole(role: Role): boolean {
    return this.current()?.roles.includes(role) ?? false;
  }
}
