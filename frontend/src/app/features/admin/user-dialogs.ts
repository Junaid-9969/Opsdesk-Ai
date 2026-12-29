import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { firstValueFrom } from 'rxjs';
import { AdminUser, Permission, Role, UserStatus } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { AppConfigStore } from '../../core/config/app-config.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { applyServerErrors, clearServerErrorOnChange } from '../../core/http/form-errors';
import { generatePassword } from '../../core/util/password';
import { ROLE_LABELS, labelize } from '../../shared/labels';
import { ALL_PERMISSIONS, ALL_ROLES } from '../../shared/permissions';

const IMPORTS = [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatCheckboxModule] as const;

export interface UserDialogData {
  user?: AdminUser;
}

/** Create a user, or edit one: name, status, roles and extra permissions. The e-mail address is fixed once created. */
@Component({
  selector: 'od-user-dialog',
  imports: [...IMPORTS],
  template: `
    <h2 mat-dialog-title>{{ data.user ? 'Edit user' : 'New user' }}</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>E-mail address</mat-label>
          <input matInput type="email" formControlName="email" autocomplete="off" [readonly]="!!data.user" />
          <mat-error>{{ form.controls.email.getError('server') ?? 'Enter a valid e-mail address.' }}</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Name</mat-label>
          <input matInput formControlName="displayName" autocomplete="off" maxlength="100" />
          <mat-error>{{ form.controls.displayName.getError('server') ?? 'Use 2 to 100 characters.' }}</mat-error>
        </mat-form-field>

        <fieldset class="roles">
          <legend>Roles</legend>
          @for (role of allRoles; track role) {
            <mat-checkbox [checked]="roles().includes(role)" (change)="toggleRole(role, $event.checked)">{{ roleLabels[role] }}</mat-checkbox>
          }
          @if (rolesTouched() && roles().length === 0) {
            <p class="od-error-text" role="alert">Choose at least one role.</p>
          }
        </fieldset>

        @if (data.user) {
          <mat-form-field appearance="outline">
            <mat-label>Status</mat-label>
            <mat-select formControlName="status">
              <mat-option value="ACTIVE">Active</mat-option>
              <mat-option value="DISABLED">Disabled (cannot sign in)</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Extra permissions</mat-label>
            <mat-select formControlName="extraPermissions" multiple>
              @for (p of allPermissions; track p) {
                <mat-option [value]="p">{{ label(p) }}</mat-option>
              }
            </mat-select>
            <mat-hint>On top of the roles. Use sparingly; every change is audited.</mat-hint>
          </mat-form-field>
        } @else {
          <mat-form-field appearance="outline">
            <mat-label>Temporary password</mat-label>
            <input matInput formControlName="temporaryPassword" autocomplete="off" spellcheck="false" />
            <button mat-button matSuffix type="button" (click)="generate()">Generate</button>
            <mat-hint>{{ policy() }} The person must change it at first sign-in.</mat-hint>
            <mat-error>{{ form.controls.temporaryPassword.getError('server') ?? 'Enter a temporary password.' }}</mat-error>
          </mat-form-field>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : data.user ? 'Save changes' : 'Create user' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    mat-form-field { width: 100%; }
    .roles { border: 1px solid var(--od-border); border-radius: 10px; padding: 8px 12px 10px; margin: 0 0 18px; display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; }
    legend { padding: 0 6px; font-size: 12.5px; color: var(--od-text-3); }
    .roles p { grid-column: 1 / -1; margin: 4px 0 0; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserDialogComponent {
  protected readonly data = inject<UserDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<UserDialogComponent, AdminUser>>(MatDialogRef);
  private readonly api = inject(AdminApi);
  private readonly appConfig = inject(AppConfigStore);

  protected readonly allRoles = ALL_ROLES;
  protected readonly allPermissions = ALL_PERMISSIONS;
  protected readonly roleLabels = ROLE_LABELS;
  protected readonly label = labelize;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly roles = signal<Role[]>(this.data.user?.roles ?? ['EMPLOYEE']);
  protected readonly rolesTouched = signal(false);
  protected readonly policy = computed(() => this.appConfig.config()?.passwordPolicy.description ?? '');

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: [this.data.user?.email ?? '', [Validators.required, Validators.email]],
    displayName: [this.data.user?.displayName ?? '', [Validators.required, Validators.minLength(2), Validators.maxLength(100)]],
    status: [(this.data.user?.status ?? 'ACTIVE') as UserStatus],
    extraPermissions: [(this.data.user?.extraPermissions ?? []) as Permission[]],
    temporaryPassword: ['', this.data.user ? [] : [Validators.required]],
  });

  constructor() {
    clearServerErrorOnChange(this.form);
    void this.appConfig.load();
  }

  protected toggleRole(role: Role, checked: boolean): void {
    this.rolesTouched.set(true);
    this.roles.update((current) => (checked ? [...new Set([...current, role])] : current.filter((r) => r !== role)));
  }

  protected generate(): void {
    this.form.controls.temporaryPassword.setValue(generatePassword());
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.rolesTouched.set(true);
    if (this.form.invalid || this.roles().length === 0) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    try {
      const saved = this.data.user
        ? await firstValueFrom(this.api.updateUser(this.data.user.id, { displayName: v.displayName.trim(), status: v.status, roles: this.roles(), extraPermissions: v.extraPermissions }))
        : await firstValueFrom(this.api.createUser({ email: v.email.trim(), displayName: v.displayName.trim(), roles: this.roles(), temporaryPassword: v.temporaryPassword }));
      this.ref.close(saved);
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

export interface ResetPasswordDialogData {
  user: AdminUser;
}

/** Sets a new temporary password; the person must change it at their next sign-in and all their sessions end. */
@Component({
  selector: 'od-reset-password-dialog',
  imports: [...IMPORTS],
  template: `
    <h2 mat-dialog-title>Reset password</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        <p class="od-muted">{{ data.user.displayName }} ({{ data.user.email }}) must choose a new password at the next sign-in.</p>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Temporary password</mat-label>
          <input matInput formControlName="temporaryPassword" autocomplete="off" spellcheck="false" />
          <button mat-button matSuffix type="button" (click)="generate()">Generate</button>
          <mat-error>{{ form.controls.temporaryPassword.getError('server') ?? 'Enter a temporary password.' }}</mat-error>
        </mat-form-field>
        <p class="od-muted od-small">Hand it over in person or by a secure channel. It is not shown again.</p>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Reset password' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `mat-form-field { width: 100%; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ResetPasswordDialogComponent {
  protected readonly data = inject<ResetPasswordDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<ResetPasswordDialogComponent, boolean>>(MatDialogRef);
  private readonly api = inject(AdminApi);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(NonNullableFormBuilder).group({ temporaryPassword: ['', Validators.required] });

  constructor() {
    clearServerErrorOnChange(this.form);
  }

  protected generate(): void {
    this.form.controls.temporaryPassword.setValue(generatePassword());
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
    try {
      await firstValueFrom(this.api.resetPassword(this.data.user.id, this.form.controls.temporaryPassword.value));
      this.ref.close(true);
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
