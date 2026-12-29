import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { AdminUser, Role, UserStatus } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { ToastService } from '../../core/ui/toast.service';
import { loaded } from '../../core/util/loaded';
import { ROLE_LABELS } from '../../shared/labels';
import { RelativeTimePipe } from '../../shared/pipes';
import { ALL_ROLES } from '../../shared/permissions';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { ResetPasswordDialogComponent, UserDialogComponent } from './user-dialogs';
import { SelectValueDirective } from '../../shared/ui/select-value';

@Component({
  selector: 'od-users-page',
  imports: [SelectValueDirective, MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent, RelativeTimePipe],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Users" subtitle="Accounts, roles and access. Every change is recorded in the audit log.">
        <button mat-flat-button type="button" (click)="create()"><od-icon name="person_add" [size]="18" /> New user</button>
      </od-page-header>

      <form class="filters od-card" role="search" aria-label="Filter users" (submit)="$event.preventDefault(); apply()">
        <label class="od-filter grow">Search
          <input class="od-input" type="search" placeholder="Name or e-mail" [value]="text()" (input)="text.set($any($event.target).value)" maxlength="100" />
        </label>
        <label class="od-filter">Role
          <select class="od-select" [value]="role()" (change)="setRole($any($event.target).value)">
            <option value="">Any role</option>
            @for (r of roles; track r) {
              <option [value]="r">{{ roleLabels[r] }}</option>
            }
          </select>
        </label>
        <label class="od-filter">Status
          <select class="od-select" [value]="status()" (change)="setStatus($any($event.target).value)">
            <option value="">Any</option>
            <option value="ACTIVE">Active</option>
            <option value="DISABLED">Disabled</option>
          </select>
        </label>
        <button mat-flat-button type="submit">Search</button>
      </form>

      @if (view.loading()) {
        <od-loading [count]="6" [height]="44" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as page) {
        @if (page.content.length === 0) {
          <div class="od-card"><od-empty icon="group_off" title="No user matches" message="Try other words or clear the filters." /></div>
        } @else {
          <div class="od-table-wrap">
            <table class="od-table">
              <caption class="sr-only">Users</caption>
              <thead><tr><th scope="col">User</th><th scope="col">Roles</th><th scope="col">Teams</th><th scope="col">Status</th><th scope="col">Last sign-in</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
              <tbody>
                @for (u of page.content; track u.id) {
                  <tr>
                    <td><div class="name">{{ u.displayName }}</div><div class="od-muted od-small">{{ u.email }}</div></td>
                    <td>
                      <div class="chips">
                        @for (r of u.roles; track r) {
                          <span class="od-badge od-badge--primary">{{ roleLabels[r] }}</span>
                        }
                        @if (u.extraPermissions.length > 0) {
                          <span class="od-badge" [title]="u.extraPermissions.join(', ')">+{{ u.extraPermissions.length }} permissions</span>
                        }
                      </div>
                    </td>
                    <td class="od-small">
                      @for (t of u.teams; track t.teamId; let last = $last) {
                        {{ t.teamName }}@if (t.teamRole === 'LEAD') { (lead)}@if (!last) {, }
                      } @empty {
                        <span class="od-muted">–</span>
                      }
                    </td>
                    <td>
                      <span class="od-badge" [class.od-badge--success]="u.status === 'ACTIVE'" [class.od-badge--danger]="u.status === 'DISABLED'">{{ u.status === 'ACTIVE' ? 'Active' : 'Disabled' }}</span>
                      @if (u.mustChangePassword) {
                        <span class="od-badge od-badge--warning" title="Has a temporary password">Temp password</span>
                      }
                    </td>
                    <td class="od-muted od-small" [title]="u.lastLoginAt ?? ''">{{ u.lastLoginAt ? (u.lastLoginAt | relTime) : 'never' }}</td>
                    <td class="actions">
                      <button mat-button type="button" (click)="edit(u)" [attr.aria-label]="'Edit ' + u.displayName">Edit</button>
                      <button mat-button type="button" (click)="reset(u)" [attr.aria-label]="'Reset password of ' + u.displayName">Reset password</button>
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <nav class="pager" aria-label="Pagination">
            <span class="od-muted">{{ page.totalElements }} {{ page.totalElements === 1 ? 'user' : 'users' }}</span>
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
    .filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: flex-end; padding: 14px 16px; }
    .grow { flex: 1 1 240px; } .grow .od-input { width: 100%; }
    .name { font-weight: 600; }
    .chips { display: flex; flex-wrap: wrap; gap: 4px; }
    .actions { text-align: right; white-space: nowrap; }
    .pager { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UsersPageComponent {
  private readonly api = inject(AdminApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);

  protected readonly roles = ALL_ROLES;
  protected readonly roleLabels = ROLE_LABELS;
  protected readonly text = signal('');
  private readonly appliedText = signal('');
  protected readonly role = signal<Role | ''>('');
  protected readonly status = signal<UserStatus | ''>('');
  protected readonly pageNumber = signal(0);
  protected readonly view = loaded(
    () => ({ q: this.appliedText(), role: this.role(), status: this.status(), page: this.pageNumber() }),
    (p) => this.api.users({ q: p.q || undefined, role: p.role || undefined, status: p.status || undefined, page: p.page, size: 20 }),
  );
  protected readonly count = computed(() => this.view.data()?.totalElements ?? 0);

  protected apply(): void {
    this.appliedText.set(this.text().trim());
    this.pageNumber.set(0);
  }

  protected setRole(value: string): void {
    this.role.set(value as Role | '');
    this.pageNumber.set(0);
  }

  protected setStatus(value: string): void {
    this.status.set(value as UserStatus | '');
    this.pageNumber.set(0);
  }

  protected async create(): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(UserDialogComponent, { data: {}, width: '520px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success(`${saved.displayName} was created`);
      this.view.reload();
    }
  }

  protected async edit(user: AdminUser): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(UserDialogComponent, { data: { user }, width: '520px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success('Changes saved');
      this.view.reload();
    }
  }

  protected async reset(user: AdminUser): Promise<void> {
    const done = await firstValueFrom(this.dialog.open(ResetPasswordDialogComponent, { data: { user }, width: '460px', maxWidth: '94vw' }).afterClosed());
    if (done) {
      this.toast.success('Password reset. Hand the temporary password to the user.');
      this.view.reload();
    }
  }
}
