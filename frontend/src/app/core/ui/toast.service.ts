import { Injectable, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';

/** Short messages at the bottom of the screen. Errors stay a little longer. */
@Injectable({ providedIn: 'root' })
export class ToastService {
  private readonly bar = inject(MatSnackBar);

  success(message: string): void {
    this.bar.open(message, 'OK', { duration: 3500, politeness: 'polite' });
  }

  info(message: string): void {
    this.bar.open(message, 'OK', { duration: 5000, politeness: 'polite' });
  }

  error(message: string): void {
    this.bar.open(message, 'Dismiss', { duration: 8000, politeness: 'assertive' });
  }
}
