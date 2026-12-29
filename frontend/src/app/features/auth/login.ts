import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Router } from '@angular/router';
import { AuthStore } from '../../core/auth/auth.store';
import { safeReturnUrl } from '../../core/auth/return-url';
import { ApiRequestError, toApiRequestError } from '../../core/http/api-request-error';
import { IconComponent } from '../../shared/ui/icon';

/** Text for a failed sign-in. The server never says whether the e-mail or the password was wrong; neither do we. */
export function loginErrorMessage(error: ApiRequestError): string {
  if (error.status === 0) {
    return error.message;
  }
  if (error.status === 429) {
    const seconds = error.retryAfterSeconds;
    if (seconds && seconds > 0) {
      const wait = seconds >= 90 ? `${Math.ceil(seconds / 60)} minutes` : `${seconds} seconds`;
      return `Too many sign-in attempts. Try again in about ${wait}.`;
    }
    return 'Too many sign-in attempts. Wait a few minutes and try again.';
  }
  if (error.status === 401 || error.code === 'INVALID_CREDENTIALS') {
    return 'The e-mail address or password is not correct.';
  }
  if (error.status >= 500) {
    return 'The service has a problem right now. Try again in a moment.';
  }
  return error.message || 'Sign-in failed. Try again.';
}

@Component({
  selector: 'od-login',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatButtonModule, IconComponent],
  templateUrl: './login.html',
  styleUrl: './auth-layout.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LoginComponent {
  private readonly auth = inject(AuthStore);
  private readonly router = inject(Router);

  /** Bound from the query string (withComponentInputBinding). */
  readonly returnUrl = input<string | undefined>();
  readonly expired = input<string | undefined>();

  protected readonly form = inject(NonNullableFormBuilder).group({
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required]],
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly reveal = signal(false);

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
    const { email, password } = this.form.getRawValue();
    try {
      await this.auth.login(email.trim(), password);
      await this.router.navigateByUrl(safeReturnUrl(this.returnUrl()) ?? '/dashboard');
    } catch (e) {
      this.error.set(loginErrorMessage(toApiRequestError(e)));
      this.form.controls.password.reset('');
    } finally {
      this.busy.set(false);
    }
  }
}
