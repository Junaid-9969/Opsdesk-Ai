import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { debounceTime, distinctUntilChanged, firstValueFrom, map, of, switchMap } from 'rxjs';
import { AdminUser, Team, TeamMember, TeamRole } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { ReferenceApi } from '../../core/api/reference.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { applyServerErrors, clearServerErrorOnChange } from '../../core/http/form-errors';
import { IconComponent } from '../../shared/ui/icon';
import { SelectValueDirective } from '../../shared/ui/select-value';

export interface TeamDialogData {
  team?: Team;
}

@Component({
  selector: 'od-team-dialog',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSlideToggleModule],
  template: `
    <h2 mat-dialog-title>{{ data.team ? 'Edit team' : 'New team' }}</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Name</mat-label>
          <input matInput formControlName="name" maxlength="100" autocomplete="off" />
          <mat-error>{{ form.controls.name.getError('server') ?? 'Enter a team name.' }}</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Description (optional)</mat-label>
          <textarea matInput formControlName="description" rows="3" maxlength="500"></textarea>
          <mat-error>{{ form.controls.description.getError('server') }}</mat-error>
        </mat-form-field>
        <mat-slide-toggle formControlName="active">Active (receives tickets)</mat-slide-toggle>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `mat-form-field { width: 100%; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TeamDialogComponent {
  protected readonly data = inject<TeamDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<TeamDialogComponent, Team>>(MatDialogRef);
  private readonly api = inject(AdminApi);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: [this.data.team?.name ?? '', [Validators.required, Validators.maxLength(100)]],
    description: [this.data.team?.description ?? ''],
    active: [this.data.team?.active ?? true],
  });

  constructor() {
    clearServerErrorOnChange(this.form);
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const request = { name: v.name.trim(), description: v.description.trim() || null, active: v.active };
    try {
      this.ref.close(await firstValueFrom(this.data.team ? this.api.updateTeam(this.data.team.id, request) : this.api.createTeam(request)));
    } catch (e) {
      const failure = toApiRequestError(e);
      if (!applyServerErrors(this.form, failure)) {
        this.error.set(failure.message);
      }
    } finally {
      this.busy.set(false);
    }
  }
}

export interface MembersDialogData {
  team: Team;
}

interface Member {
  userId: string;
  displayName: string;
  email: string;
  teamRole: TeamRole;
}

/** Replaces the members of a team. Adding looks users up by name or e-mail; each member is a member or a lead. */
@Component({
  selector: 'od-team-members-dialog',
  imports: [SelectValueDirective, ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, IconComponent],
  template: `
    <h2 mat-dialog-title>Members of {{ data.team.name }}</h2>
    <mat-dialog-content>
      @if (error(); as message) {
        <p class="od-error-text" role="alert">{{ message }}</p>
      }
      <mat-form-field appearance="outline">
        <mat-label>Add a person</mat-label>
        <input matInput [formControl]="query" placeholder="Name or e-mail" autocomplete="off" />
      </mat-form-field>
      @if (candidates().length > 0) {
        <ul class="candidates">
          @for (u of candidates(); track u.id) {
            <li>
              <span><strong>{{ u.displayName }}</strong> <span class="od-muted od-small">{{ u.email }}</span></span>
              <button mat-button type="button" (click)="add(u)">Add</button>
            </li>
          }
        </ul>
      }

      <h3>{{ members().length }} {{ members().length === 1 ? 'member' : 'members' }}</h3>
      @if (loading()) {
        <p class="od-muted">Loading…</p>
      }
      <ul class="members">
        @for (m of members(); track m.userId) {
          <li>
            <span class="who"><strong>{{ m.displayName }}</strong><span class="od-muted od-small">{{ m.email }}</span></span>
            <select class="od-select" [value]="m.teamRole" (change)="setRole(m.userId, $any($event.target).value)" [attr.aria-label]="'Role of ' + m.displayName">
              <option value="MEMBER">Member</option>
              <option value="LEAD">Lead</option>
            </select>
            <button mat-icon-button type="button" (click)="remove(m.userId)" [attr.aria-label]="'Remove ' + m.displayName"><od-icon name="close" /></button>
          </li>
        } @empty {
          @if (!loading()) {
            <li class="od-muted">Nobody yet.</li>
          }
        }
      </ul>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>Cancel</button>
      <button mat-flat-button type="button" [disabled]="busy() || loading()" (click)="save()">{{ busy() ? 'Saving…' : 'Save members' }}</button>
    </mat-dialog-actions>
  `,
  styles: `
    mat-form-field { width: 100%; }
    ul { list-style: none; margin: 0; padding: 0; }
    .candidates { margin: -8px 0 14px; border: 1px solid var(--od-border); border-radius: 10px; }
    .candidates li, .members li { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 6px 10px; }
    .candidates li + li, .members li + li { border-top: 1px solid var(--od-border); }
    .members { border: 1px solid var(--od-border); border-radius: 10px; }
    .who { display: flex; flex-direction: column; flex: 1; min-width: 0; }
    h3 { margin: 6px 0 8px; font-size: 14px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TeamMembersDialogComponent {
  protected readonly data = inject<MembersDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<TeamMembersDialogComponent, boolean>>(MatDialogRef);
  private readonly admin = inject(AdminApi);
  private readonly reference = inject(ReferenceApi);

  protected readonly members = signal<Member[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly query = inject(NonNullableFormBuilder).control('');

  private readonly found = toSignal(
    this.query.valueChanges.pipe(
      debounceTime(300),
      map((v) => v.trim()),
      distinctUntilChanged(),
      switchMap((q) => (q.length < 2 ? of<AdminUser[]>([]) : this.admin.users({ q, status: 'ACTIVE', size: 6 }).pipe(map((page) => page.content)))),
    ),
    { initialValue: [] as AdminUser[] },
  );
  protected candidates(): AdminUser[] {
    const current = new Set(this.members().map((m) => m.userId));
    return this.found().filter((u) => !current.has(u.id));
  }

  constructor() {
    this.reference.teamMembers(this.data.team.id).subscribe({
      next: (list: TeamMember[]) => {
        this.members.set(list.map((m) => ({ userId: m.userId, displayName: m.displayName, email: m.email, teamRole: m.teamRole })));
        this.loading.set(false);
      },
      error: (e: unknown) => {
        this.error.set(toApiRequestError(e).message);
        this.loading.set(false);
      },
    });
  }

  protected add(user: AdminUser): void {
    this.members.update((list) => [...list, { userId: user.id, displayName: user.displayName, email: user.email, teamRole: 'MEMBER' }]);
    this.query.setValue('');
  }

  protected remove(userId: string): void {
    this.members.update((list) => list.filter((m) => m.userId !== userId));
  }

  protected setRole(userId: string, role: string): void {
    this.members.update((list) => list.map((m) => (m.userId === userId ? { ...m, teamRole: role as TeamRole } : m)));
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await firstValueFrom(this.admin.setTeamMembers(this.data.team.id, { members: this.members().map((m) => ({ userId: m.userId, teamRole: m.teamRole })) }));
      this.ref.close(true);
    } catch (e) {
      this.error.set(toApiRequestError(e).message);
    } finally {
      this.busy.set(false);
    }
  }
}
