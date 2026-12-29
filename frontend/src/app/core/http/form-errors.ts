import { AbstractControl, FormGroup } from '@angular/forms';
import { ApiRequestError } from './api-request-error';

/**
 * Puts the server's per-field messages on the matching form controls (as the "server" error) so Material shows them next to
 * the field. Returns true when at least one message found its field; otherwise the caller shows the general message.
 */
export function applyServerErrors(form: FormGroup, error: ApiRequestError): boolean {
  let applied = false;
  for (const fieldError of error.fieldErrors) {
    const control: AbstractControl | null = form.get(fieldError.field);
    if (control) {
      control.setErrors({ server: fieldError.message });
      control.markAsTouched();
      applied = true;
    }
  }
  return applied;
}

/** Clears a "server" error as soon as the user edits the field again, so the message does not outlive the mistake. */
export function clearServerErrorOnChange(form: FormGroup): void {
  for (const control of Object.values(form.controls)) {
    control.valueChanges.subscribe(() => {
      if (control.hasError('server')) {
        const { server: _removed, ...rest } = control.errors ?? {};
        control.setErrors(Object.keys(rest).length > 0 ? rest : null);
      }
    });
  }
}
