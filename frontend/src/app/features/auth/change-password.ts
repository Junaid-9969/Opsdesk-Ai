import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { AuthStore } from '../../core/auth/auth.store';
import { AppConfigStore } from '../../core/config/app-config.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { IconComponent } from '../../shared/ui/icon';

function sameAsNew(group: AbstractControl): ValidationErrors | null {
  const next = group.get('newPassword')?.value as string;
  const again = group.get('confirm')?.value as string;
  return next && again && next !== again ? { mismatch: true } : null;
}

@Component({
  selector: 'od-change-password',
  imports: [ReactiveFormsModule, RouterLink, MatFormFieldModule, MatInputModule, MatButtonModule, IconComponent],
  templateUrl: './change-password.html',
  styleUrl: './auth-layout.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChangePasswordComponent implements OnInit {
  protected readonly auth = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly appConfig = inject(AppConfigStore);

  protected readonly policy = computed(
    () => this.appConfig.config()?.passwordPolicy.description ?? 'Choose a password you do not use anywhere else.',
  );
  protected readonly form = inject(NonNullableFormBuilder).group(
    {
      currentPassword: ['', Validators.required],
      newPassword: ['', [Validators.required, Validators.minLength(8)]],
      confirm: ['', Validators.required],
    },
    { validators: sameAsNew },
  );
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly reveal = signal(false);

  ngOnInit(): void {
    void this.appConfig.load();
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
    const { currentPassword, newPassword } = this.form.getRawValue();
    try {
      await this.auth.changePassword(currentPassword, newPassword);
      this.toast.success('Password changed.');
      await this.router.navigate(['/dashboard']);
    } catch (e) {
      const error = toApiRequestError(e);
      const current = error.fieldMessage('currentPassword');
      const next = error.fieldMessage('newPassword');
      if (current) {
        this.form.controls.currentPassword.setErrors({ server: current });
      }
      if (next) {
        this.form.controls.newPassword.setErrors({ server: next });
      }
      this.error.set(current || next ? null : error.message);
    } finally {
      this.busy.set(false);
    }
  }
}
