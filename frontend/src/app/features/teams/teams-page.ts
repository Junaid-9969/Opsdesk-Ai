import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { Team } from '../../core/api/api.models';
import { ReferenceApi } from '../../core/api/reference.api';
import { AuthStore } from '../../core/auth/auth.store';
import { ToastService } from '../../core/ui/toast.service';
import { loaded, loadedOnce } from '../../core/util/loaded';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { TeamDialogComponent, TeamMembersDialogComponent } from './team-dialogs';

@Component({
  selector: 'od-teams-page',
  imports: [MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Teams" subtitle="Support teams and the queues tickets are routed to.">
        @if (canManage()) {
          <button mat-flat-button type="button" (click)="create()"><od-icon name="add" [size]="18" /> New team</button>
        }
      </od-page-header>

      @if (teams.loading()) {
        <od-loading [count]="3" [height]="110" />
      } @else if (teams.error(); as err) {
        <od-error-state [message]="err.message" (retry)="teams.reload()" />
      } @else if (teams.data(); as list) {
        @if (list.length === 0) {
          <div class="od-card"><od-empty icon="groups" title="No teams yet" [message]="canManage() ? 'Create a team, then add its members.' : 'An administrator has not created any team.'" /></div>
        } @else {
          <ul class="grid">
            @for (t of list; track t.id) {
              <li class="od-card team">
                <div class="head">
                  <h2>{{ t.name }}</h2>
                  <span class="od-badge" [class.od-badge--success]="t.active">{{ t.active ? 'Active' : 'Inactive' }}</span>
                </div>
                <p class="od-muted">{{ t.description || 'No description.' }}</p>
                <p class="od-small"><strong>{{ t.memberCount }}</strong> {{ t.memberCount === 1 ? 'member' : 'members' }}
                  @if (t.leads.length > 0) {
                    · led by {{ leadNames(t) }}
                  }
                </p>
                <div class="actions">
                  <button mat-stroked-button type="button" (click)="toggle(t)" [attr.aria-expanded]="open() === t.id">{{ open() === t.id ? 'Hide members' : 'Show members' }}</button>
                  @if (canManage()) {
                    <button mat-button type="button" (click)="edit(t)">Edit</button>
                    <button mat-button type="button" (click)="manage(t)">Manage members</button>
                  }
                </div>
                @if (open() === t.id) {
                  <div class="members">
                    @if (members.loading()) {
                      <p class="od-muted">Loading…</p>
                    } @else if (members.error(); as e) {
                      <p class="od-error-text" role="alert">{{ e.message }}</p>
                    } @else if (members.data(); as ms) {
                      <table class="od-table">
                        <thead><tr><th scope="col">Name</th><th scope="col">Role</th><th scope="col" class="od-num">Open tickets</th></tr></thead>
                        <tbody>
                          @for (m of ms; track m.userId) {
                            <tr><td>{{ m.displayName }}</td><td>{{ m.teamRole === 'LEAD' ? 'Lead' : 'Member' }}</td><td class="od-num">{{ m.openTickets }}</td></tr>
                          } @empty {
                            <tr><td colspan="3" class="od-muted">Nobody yet.</td></tr>
                          }
                        </tbody>
                      </table>
                    }
                  </div>
                }
              </li>
            }
          </ul>
        }
      }
    </div>
  `,
  styles: `
    .grid { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 16px; align-items: start; }
    .team { display: flex; flex-direction: column; gap: 8px; }
    .head { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
    .actions { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 4px; }
    .members { margin-top: 6px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TeamsPageComponent {
  private readonly reference = inject(ReferenceApi);
  private readonly auth = inject(AuthStore);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);

  protected readonly teams = loadedOnce(() => this.reference.teams());
  protected readonly open = signal<string | null>(null);
  protected readonly members = loaded(
    () => this.open() ?? undefined,
    (id) => this.reference.teamMembers(id),
  );
  protected readonly canManage = computed(() => this.auth.has('TEAM_MANAGE'));

  protected leadNames(team: Team): string {
    return team.leads.map((l) => l.displayName).join(', ');
  }

  protected toggle(team: Team): void {
    this.open.set(this.open() === team.id ? null : team.id);
  }

  protected async create(): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(TeamDialogComponent, { data: {}, width: '480px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success('Team created');
      this.teams.reload();
    }
  }

  protected async edit(team: Team): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(TeamDialogComponent, { data: { team }, width: '480px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success('Team saved');
      this.teams.reload();
    }
  }

  protected async manage(team: Team): Promise<void> {
    const done = await firstValueFrom(this.dialog.open(TeamMembersDialogComponent, { data: { team }, width: '560px', maxWidth: '94vw' }).afterClosed());
    if (done) {
      this.toast.success('Members saved');
      this.teams.reload();
      this.members.reload();
    }
  }
}
