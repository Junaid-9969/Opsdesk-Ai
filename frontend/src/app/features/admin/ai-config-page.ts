import { ChangeDetectionStrategy, Component, effect, inject, signal, untracked } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { firstValueFrom } from 'rxjs';
import { AiAdminConfig, AiFeature } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { applyServerErrors } from '../../core/http/form-errors';
import { ToastService } from '../../core/ui/toast.service';
import { loadedOnce } from '../../core/util/loaded';
import { labelize } from '../../shared/labels';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

const FEATURES: Array<{ key: AiFeature; title: string; text: string }> = [
  { key: 'TRIAGE', title: 'Ticket triage', text: 'Suggest category, priority and team for a new ticket.' },
  { key: 'KB_RECOMMENDATIONS', title: 'Help-article suggestions', text: 'Suggest articles while a ticket is written or read. Works through full-text search even without AI.' },
  { key: 'SUMMARY', title: 'Incident summary', text: 'Summarise a long ticket for a hand-over.' },
  { key: 'SUGGEST_REPLY', title: 'Suggested reply', text: 'Draft a reply that the agent reviews before sending.' },
  { key: 'NL_SEARCH', title: 'Plain-language search', text: 'Turn a sentence into ticket filters.' },
  { key: 'INSIGHTS', title: 'Recurring-problem insight', text: 'Interpret the recurring-problem statistics.' },
];

@Component({
  selector: 'od-ai-config-page',
  imports: [ReactiveFormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSlideToggleModule, PageHeaderComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="AI configuration" subtitle="AI is optional. Without it every other part of OpsDesk works as normal." />

      @if (config.loading()) {
        <od-loading [count]="3" [height]="80" />
      } @else if (config.error(); as err) {
        <od-error-state [message]="err.message" (retry)="config.reload()" />
      } @else if (config.data(); as c) {
        <section class="od-card status" aria-labelledby="st-h">
          <h2 id="st-h"><od-icon name="smart_toy" /> Provider</h2>
          @if (!c.providerConfigured) {
            <p><span class="od-badge od-badge--warning">Not connected</span></p>
            <p>No AI provider is connected to this server, so every AI feature is off and says so wherever it would appear. Nothing is simulated.</p>
          } @else {
            <p><span class="od-badge od-badge--success">Connected</span> {{ c.provider }}{{ c.defaultModel ? ' · ' + c.defaultModel : '' }}</p>
          }
          @if (status.data(); as s) {
            <p class="od-muted od-small">{{ s.message }}</p>
            <p class="od-muted od-small">Use today: {{ s.limits.usedToday }} of {{ s.limits.perDay }} requests per person.</p>
          }
          <p class="od-muted od-small">Provider and API key are server settings (environment variables). They are never entered or shown in this page, and never reach the browser.</p>
        </section>

        <form class="od-card od-stack" [formGroup]="form" (ngSubmit)="save()" novalidate>
          @if (error(); as message) {
            <p class="od-error-text" role="alert">{{ message }}</p>
          }
          <mat-slide-toggle formControlName="enabled">Allow AI features for this organisation</mat-slide-toggle>

          <fieldset formGroupName="features" class="features">
            <legend>Features</legend>
            @for (f of features; track f.key) {
              <div class="feature">
                <mat-slide-toggle [formControlName]="f.key">{{ f.title }}</mat-slide-toggle>
                <span class="od-muted od-small">{{ f.text }}</span>
              </div>
            }
          </fieldset>

          <mat-form-field appearance="outline">
            <mat-label>Model (optional)</mat-label>
            <input matInput formControlName="model" maxlength="100" autocomplete="off" [placeholder]="c.defaultModel ?? 'Server default'" />
            <mat-hint>Overrides the server default model. Leave empty to use the default.</mat-hint>
            <mat-error>{{ form.controls.model.getError('server') }}</mat-error>
          </mat-form-field>
          <div class="pair">
            <mat-form-field appearance="outline">
              <mat-label>Requests per person per minute</mat-label>
              <input matInput type="number" min="1" max="120" formControlName="perUserPerMinute" />
              <mat-error>{{ form.controls.perUserPerMinute.getError('server') ?? 'Enter 1 to 120.' }}</mat-error>
            </mat-form-field>
            <mat-form-field appearance="outline">
              <mat-label>Requests per person per day</mat-label>
              <input matInput type="number" min="1" max="5000" formControlName="perUserPerDay" />
              <mat-error>{{ form.controls.perUserPerDay.getError('server') ?? 'Enter 1 to 5000.' }}</mat-error>
            </mat-form-field>
          </div>
          <div><button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save' }}</button></div>
        </form>
      }
    </div>
  `,
  styles: `
    .status h2 { display: flex; gap: 8px; align-items: center; }
    .status p { margin-bottom: 8px; }
    .features { border: 1px solid var(--od-border); border-radius: 12px; padding: 6px 14px 12px; margin: 0; display: flex; flex-direction: column; gap: 12px; }
    legend { padding: 0 6px; font-size: 12.5px; color: var(--od-text-3); }
    .feature { display: flex; flex-direction: column; gap: 2px; }
    .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
    @media (max-width: 640px) { .pair { grid-template-columns: 1fr; } }
    mat-form-field { width: 100%; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AiConfigPageComponent {
  private readonly api = inject(AdminApi);
  private readonly toast = inject(ToastService);
  protected readonly features = FEATURES;
  protected readonly label = labelize;
  protected readonly config = loadedOnce(() => this.api.aiConfig());
  protected readonly status = loadedOnce(() => this.api.aiStatus());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private filled = false;

  protected readonly form = inject(NonNullableFormBuilder).group({
    enabled: [true],
    model: [''],
    features: inject(NonNullableFormBuilder).group({
      TRIAGE: [true], KB_RECOMMENDATIONS: [true], SUMMARY: [true], SUGGEST_REPLY: [true], NL_SEARCH: [true], INSIGHTS: [true],
    }),
    perUserPerMinute: [10, [Validators.required, Validators.min(1), Validators.max(120)]],
    perUserPerDay: [200, [Validators.required, Validators.min(1), Validators.max(5000)]],
  });

  constructor() {
    effect(() => {
      const c = this.config.data();
      if (c && !untracked(() => this.filled)) {
        untracked(() => this.fill(c));
      }
    });
  }

  private fill(c: AiAdminConfig): void {
    this.filled = true;
    this.form.patchValue({ enabled: c.enabled, model: c.model ?? '', features: c.features, perUserPerMinute: c.perUserPerMinute, perUserPerDay: c.perUserPerDay });
  }

  protected async save(): Promise<void> {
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
    try {
      await firstValueFrom(
        this.api.updateAiConfig({ enabled: v.enabled, model: v.model.trim() || null, features: v.features as Record<AiFeature, boolean>, perUserPerMinute: Number(v.perUserPerMinute), perUserPerDay: Number(v.perUserPerDay) }),
      );
      this.toast.success('AI configuration saved');
      this.status.reload();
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
