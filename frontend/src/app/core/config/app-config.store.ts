import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { API_BASE } from '../api/http';
import { AppConfig } from '../api/api.models';

/** Server-provided limits and rules (field lengths, upload rules, password policy). Loaded once after sign-in. */
@Injectable({ providedIn: 'root' })
export class AppConfigStore {
  private readonly http = inject(HttpClient);
  private readonly value = signal<AppConfig | null>(null);
  readonly config = this.value.asReadonly();

  async load(): Promise<AppConfig | null> {
    if (this.value()) {
      return this.value();
    }
    try {
      this.value.set(await firstValueFrom(this.http.get<AppConfig>(`${API_BASE}/meta/config`)));
    } catch {
      this.value.set(null);
    }
    return this.value();
  }

  get limits(): AppConfig['limits'] {
    return this.value()?.limits ?? { titleMax: 200, descriptionMax: 10000, commentMax: 5000, resolutionSummaryMax: 2000 };
  }
}
