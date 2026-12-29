import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import { catchError, debounceTime, distinctUntilChanged, firstValueFrom, map, of, switchMap } from 'rxjs';
import { AiApi } from '../../core/api/ai.api';
import { CreateTicketRequest, KbRecommendation, Level, TicketType } from '../../core/api/api.models';
import { ReferenceApi } from '../../core/api/reference.api';
import { TicketsApi } from '../../core/api/tickets.api';
import { AuthStore } from '../../core/auth/auth.store';
import { AppConfigStore } from '../../core/config/app-config.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { loadedOnce } from '../../core/util/loaded';
import { LEVELS, TICKET_TYPES, labelize } from '../../shared/labels';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent } from '../../shared/ui/states';

/** "vpn, VPN , outlook" becomes ["vpn", "outlook"]: trimmed, de-duplicated without regard to case. */
export function parseTags(text: string): string[] {
  const seen = new Set<string>();
  const tags: string[] = [];
  for (const part of text.split(',')) {
    const tag = part.trim();
    if (tag && !seen.has(tag.toLowerCase())) {
      seen.add(tag.toLowerCase());
      tags.push(tag);
    }
  }
  return tags;
}

@Component({
  selector: 'od-ticket-create',
  imports: [ReactiveFormsModule, RouterLink, MatButtonModule, MatButtonToggleModule, MatFormFieldModule, MatInputModule, MatSelectModule, PageHeaderComponent, ErrorStateComponent, IconComponent],
  templateUrl: './ticket-create.html',
  styleUrl: './ticket-create.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TicketCreateComponent {
  private readonly api = inject(TicketsApi);
  private readonly reference = inject(ReferenceApi);
  private readonly ai = inject(AiApi);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly auth = inject(AuthStore);
  protected readonly limits = inject(AppConfigStore).limits;

  protected readonly types = TICKET_TYPES;
  protected readonly levels = LEVELS;
  protected readonly label = labelize;
  protected readonly categories = loadedOnce(() => this.reference.categories());

  protected readonly form = inject(NonNullableFormBuilder).group({
    ticketType: ['INCIDENT' as TicketType, Validators.required],
    title: ['', [Validators.required, Validators.minLength(5), Validators.maxLength(this.limits.titleMax)]],
    description: ['', [Validators.required, Validators.minLength(10), Validators.maxLength(this.limits.descriptionMax)]],
    categoryId: ['', Validators.required],
    impact: ['MEDIUM' as Level, Validators.required],
    urgency: ['MEDIUM' as Level, Validators.required],
    tags: [''],
  });

  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private idempotencyKey: string | null = null;

  private readonly selectedType = toSignal(this.form.controls.ticketType.valueChanges, { initialValue: this.form.controls.ticketType.value });
  /** Only the categories that apply to the chosen type. */
  protected readonly categoryChoices = computed(() => {
    const type = this.selectedType();
    return (this.categories.data() ?? []).filter((c) => c.active && (c.ticketType === null || c.ticketType === type));
  });

  protected readonly titleLength = toSignal(this.form.controls.title.valueChanges.pipe(map((v) => v.length)), { initialValue: 0 });
  protected readonly descriptionLength = toSignal(this.form.controls.description.valueChanges.pipe(map((v) => v.length)), { initialValue: 0 });

  /** Articles that may already solve the problem, found while the user types. Works without any AI provider. */
  protected readonly suggestions = toSignal<KbRecommendation[] | null>(
    this.form.valueChanges.pipe(
      debounceTime(700),
      map((v) => ({ title: (v.title ?? '').trim(), description: (v.description ?? '').trim() })),
      distinctUntilChanged((a, b) => a.title === b.title && a.description === b.description),
      switchMap((v) =>
        v.title.length < 8 || !this.auth.hasAny('AI_SELF_SERVICE', 'AI_ASSIST')
          ? of(null)
          : this.ai.kbRecommendations({ title: v.title, description: v.description || v.title }).pipe(
              map((r) => r.recommendations.slice(0, 4)),
              catchError(() => of(null)),
            ),
      ),
    ),
    { initialValue: null },
  );

  constructor() {
    // a changed form is a new request, so it gets a new idempotency key; a retry of the same form keeps its key
    this.form.valueChanges.subscribe(() => (this.idempotencyKey = null));
    this.form.controls.ticketType.valueChanges.subscribe(() => {
      const current = this.form.controls.categoryId.value;
      if (current && !this.categoryChoices().some((c) => c.id === current)) {
        this.form.controls.categoryId.setValue('');
      }
    });
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    const tags = parseTags(this.form.controls.tags.value);
    if (tags.length > 8 || tags.some((t) => t.length < 2 || t.length > 30)) {
      this.form.controls.tags.setErrors({ tags: true });
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const value = this.form.getRawValue();
    const request: CreateTicketRequest = {
      title: value.title.trim(),
      description: value.description.trim(),
      ticketType: value.ticketType,
      categoryId: value.categoryId,
      impact: value.impact,
      urgency: value.urgency,
      ...(tags.length > 0 ? { tags } : {}),
    };
    this.idempotencyKey ??= crypto.randomUUID();
    try {
      const ticket = await firstValueFrom(this.api.create(request, this.idempotencyKey));
      this.toast.success(`${ticket.ticketNumber} created`);
      await this.router.navigate(['/tickets', ticket.id]);
    } catch (e) {
      const failure = toApiRequestError(e);
      let shown = false;
      for (const field of ['title', 'description', 'categoryId', 'impact', 'urgency', 'tags'] as const) {
        const message = failure.fieldMessage(field);
        if (message) {
          this.form.controls[field].setErrors({ server: message });
          shown = true;
        }
      }
      this.error.set(shown ? 'Please check the highlighted fields.' : failure.message);
    } finally {
      this.busy.set(false);
    }
  }
}
