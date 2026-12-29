import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { debounceTime, distinctUntilChanged, firstValueFrom, map, of, startWith, switchMap } from 'rxjs';
import {
  Level,
  Priority,
  TeamMember,
  TeamRef,
  TicketDetail,
  TicketLinkType,
  TicketSummary,
  TransitionOption,
  UpdateTicketRequest,
} from '../../core/api/api.models';
import { ReferenceApi } from '../../core/api/reference.api';
import { TicketsApi } from '../../core/api/tickets.api';
import { AppConfigStore } from '../../core/config/app-config.store';
import { applyServerErrors, clearServerErrorOnChange } from '../../core/http/form-errors';
import { toApiRequestError } from '../../core/http/api-request-error';
import { loadedOnce } from '../../core/util/loaded';
import { LEVELS, PRIORITIES, labelize } from '../../shared/labels';
import { StatusBadgeComponent } from '../../shared/ui/badges';
import { parseTags } from './ticket-create';

const DIALOG_IMPORTS = [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule] as const;

// ------------------------------------------------------------------------------------------ status change
export interface TransitionDialogData {
  ticket: TicketDetail;
  option: TransitionOption;
}

/** Moves the ticket to another status. The server decides which moves exist and what each one requires. */
@Component({
  selector: 'od-transition-dialog',
  imports: [...DIALOG_IMPORTS],
  template: `
    <h2 mat-dialog-title>{{ data.option.label }}</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        <p class="od-muted ref">{{ data.ticket.ticketNumber }} · {{ data.ticket.title }}</p>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        @if (data.option.requiresResolutionSummary) {
          <mat-form-field appearance="outline">
            <mat-label>How was it resolved?</mat-label>
            <textarea matInput formControlName="resolutionSummary" rows="4" [maxlength]="limits.resolutionSummaryMax" cdkFocusInitial></textarea>
            <mat-hint>The requester sees this summary.</mat-hint>
            <mat-error>{{ form.controls.resolutionSummary.getError('server') ?? 'Describe what fixed the problem.' }}</mat-error>
          </mat-form-field>
        }
        <mat-form-field appearance="outline">
          <mat-label>{{ data.option.requiresComment ? 'Message to the requester' : 'Comment (optional)' }}</mat-label>
          <textarea matInput formControlName="comment" rows="4" [maxlength]="limits.commentMax" [attr.cdkFocusInitial]="data.option.requiresResolutionSummary ? null : ''"></textarea>
          @if (data.option.requiresComment) {
            <mat-hint>Visible to the requester.</mat-hint>
          }
          <mat-error>{{ form.controls.comment.getError('server') ?? 'Write a short message.' }}</mat-error>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : data.option.label }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `.ref { margin: 0 0 12px; } mat-form-field { width: 100%; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TransitionDialogComponent {
  protected readonly data = inject<TransitionDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<TransitionDialogComponent, TicketDetail>>(MatDialogRef);
  private readonly api = inject(TicketsApi);
  protected readonly limits = inject(AppConfigStore).limits;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(NonNullableFormBuilder).group({
    comment: [''],
    resolutionSummary: [''],
  });

  constructor() {
    if (this.data.option.requiresComment) {
      this.form.controls.comment.addValidators(Validators.required);
    }
    if (this.data.option.requiresResolutionSummary) {
      this.form.controls.resolutionSummary.addValidators(Validators.required);
    }
    clearServerErrorOnChange(this.form);
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.form.controls.comment.setValue(this.form.controls.comment.value.trim());
    this.form.controls.resolutionSummary.setValue(this.form.controls.resolutionSummary.value.trim());
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const { comment, resolutionSummary } = this.form.getRawValue();
    try {
      const updated = await firstValueFrom(
        this.api.transition(this.data.ticket.id, {
          to: this.data.option.to,
          ...(comment ? { comment } : {}),
          ...(resolutionSummary ? { resolutionSummary } : {}),
        }),
      );
      this.ref.close(updated);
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

// ------------------------------------------------------------------------------------------ assignment
export interface AssignDialogData {
  ticket: TicketDetail;
}

/** Assigns the ticket to a person, hands it to another team's queue, or returns it to its queue. */
@Component({
  selector: 'od-assign-dialog',
  imports: [...DIALOG_IMPORTS],
  template: `
    <h2 mat-dialog-title>Assign ticket</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        <p class="od-muted ref">{{ data.ticket.ticketNumber }} · {{ data.ticket.title }}</p>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Team queue</mat-label>
          <mat-select formControlName="teamId">
            @for (team of teams(); track team.id) {
              <mat-option [value]="team.id">{{ team.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Assignee</mat-label>
          <mat-select formControlName="assigneeId">
            <mat-option value="">Nobody (leave in the team queue)</mat-option>
            @for (member of members(); track member.userId) {
              <mat-option [value]="member.userId">{{ member.displayName }} ({{ member.openTickets }} open)</mat-option>
            }
          </mat-select>
          @if (membersFailed()) {
            <mat-hint>The team members could not be loaded.</mat-hint>
          }
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Reason (optional)</mat-label>
          <input matInput formControlName="reason" maxlength="500" />
          <mat-hint>Kept in the ticket history.</mat-hint>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Assign' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `.ref { margin: 0 0 12px; } mat-form-field { width: 100%; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AssignDialogComponent implements OnInit {
  protected readonly data = inject<AssignDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<AssignDialogComponent, TicketDetail>>(MatDialogRef);
  private readonly api = inject(TicketsApi);
  private readonly reference = inject(ReferenceApi);

  protected readonly teams = signal<TeamRef[]>([]);
  protected readonly members = signal<TeamMember[]>([]);
  protected readonly membersFailed = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(NonNullableFormBuilder).group({
    teamId: [this.data.ticket.team?.id ?? ''],
    assigneeId: [this.data.ticket.assignee?.id ?? ''],
    reason: [''],
  });

  constructor() {
    this.form.controls.teamId.valueChanges.pipe(startWith(this.form.controls.teamId.value)).subscribe((teamId) => void this.loadMembers(teamId));
  }

  ngOnInit(): void {
    this.reference.teamDirectory().subscribe({ next: (list) => this.teams.set(list), error: () => this.teams.set(this.data.ticket.team ? [this.data.ticket.team] : []) });
  }

  private async loadMembers(teamId: string): Promise<void> {
    this.membersFailed.set(false);
    if (!teamId) {
      this.members.set([]);
      return;
    }
    try {
      this.members.set(await firstValueFrom(this.reference.teamMembers(teamId)));
    } catch {
      this.members.set([]);
      this.membersFailed.set(true);
    }
    const chosen = this.form.controls.assigneeId.value;
    if (chosen && !this.members().some((m) => m.userId === chosen)) {
      this.form.controls.assigneeId.setValue('');
    }
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const { teamId, assigneeId, reason } = this.form.getRawValue();
    try {
      const updated = await firstValueFrom(
        this.api.assign(this.data.ticket.id, {
          assigneeId: assigneeId || null,
          ...(teamId && teamId !== this.data.ticket.team?.id ? { teamId } : {}),
          ...(reason.trim() ? { reason: reason.trim() } : {}),
        }),
      );
      this.ref.close(updated);
    } catch (e) {
      this.error.set(toApiRequestError(e).message);
    } finally {
      this.busy.set(false);
    }
  }
}

// ------------------------------------------------------------------------------------------ edit
export interface EditDialogData {
  ticket: TicketDetail;
}

/** Staff edit of the classification: title, category, priority (an override needs a reason), impact, urgency, tags. */
@Component({
  selector: 'od-edit-ticket-dialog',
  imports: [...DIALOG_IMPORTS],
  template: `
    <h2 mat-dialog-title>Edit {{ data.ticket.ticketNumber }}</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Title</mat-label>
          <input matInput formControlName="title" [maxlength]="limits.titleMax" />
          <mat-error>{{ form.controls.title.getError('server') ?? 'Use 5 to ' + limits.titleMax + ' characters.' }}</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Category</mat-label>
          <mat-select formControlName="categoryId">
            @for (c of categoryChoices(); track c.id) {
              <mat-option [value]="c.id">{{ c.name }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <div class="trio">
          <mat-form-field appearance="outline">
            <mat-label>Priority</mat-label>
            <mat-select formControlName="priority">
              @for (p of priorities; track p) {
                <mat-option [value]="p">{{ label(p) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Impact</mat-label>
            <mat-select formControlName="impact">
              @for (l of levels; track l) {
                <mat-option [value]="l">{{ label(l) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Urgency</mat-label>
            <mat-select formControlName="urgency">
              @for (l of levels; track l) {
                <mat-option [value]="l">{{ label(l) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </div>
        @if (priorityChanged()) {
          <mat-form-field appearance="outline">
            <mat-label>Why is the priority changed?</mat-label>
            <input matInput formControlName="reason" maxlength="500" />
            <mat-hint>Required, and kept in the history.</mat-hint>
            <mat-error>{{ form.controls.reason.getError('server') ?? 'Explain the change.' }}</mat-error>
          </mat-form-field>
        }
        <mat-form-field appearance="outline">
          <mat-label>Tags</mat-label>
          <input matInput formControlName="tags" />
          <mat-hint>Separate with commas.</mat-hint>
          <mat-error>{{ form.controls.tags.getError('server') ?? 'Up to 8 tags of 2 to 30 characters.' }}</mat-error>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save changes' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `mat-form-field { width: 100%; } .trio { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; } @media (max-width: 560px) { .trio { grid-template-columns: 1fr; } }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EditTicketDialogComponent {
  protected readonly data = inject<EditDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<EditTicketDialogComponent, TicketDetail>>(MatDialogRef);
  private readonly api = inject(TicketsApi);
  private readonly reference = inject(ReferenceApi);
  protected readonly limits = inject(AppConfigStore).limits;
  protected readonly priorities = PRIORITIES;
  protected readonly levels = LEVELS;
  protected readonly label = labelize;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly categories = loadedOnce(() => this.reference.categories(this.data.ticket.ticketType));
  protected readonly categoryChoices = computed(() => this.categories.data() ?? []);

  protected readonly form = inject(NonNullableFormBuilder).group({
    title: [this.data.ticket.title, [Validators.required, Validators.minLength(5), Validators.maxLength(this.limits.titleMax)]],
    categoryId: [this.data.ticket.category.id, Validators.required],
    priority: [this.data.ticket.priority as Priority],
    impact: [this.data.ticket.impact as Level],
    urgency: [this.data.ticket.urgency as Level],
    tags: [this.data.ticket.tags.join(', ')],
    reason: [''],
  });
  protected readonly priorityChanged = toSignal(
    this.form.controls.priority.valueChanges.pipe(
      startWith(this.form.controls.priority.value),
      map((p) => p !== this.data.ticket.priority),
    ),
    { initialValue: false },
  );

  constructor() {
    this.form.controls.priority.valueChanges.subscribe((p) => {
      const reason = this.form.controls.reason;
      if (p !== this.data.ticket.priority) {
        reason.addValidators(Validators.required);
      } else {
        reason.removeValidators(Validators.required);
      }
      reason.updateValueAndValidity();
    });
    clearServerErrorOnChange(this.form);
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    const ticket = this.data.ticket;
    const value = this.form.getRawValue();
    const tags = parseTags(value.tags);
    if (tags.length > 8 || tags.some((t) => t.length < 2 || t.length > 30)) {
      this.form.controls.tags.setErrors({ tags: true });
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const changes: UpdateTicketRequest = {};
    if (value.title.trim() !== ticket.title) {
      changes.title = value.title.trim();
    }
    if (value.categoryId !== ticket.category.id) {
      changes.categoryId = value.categoryId;
    }
    if (value.priority !== ticket.priority) {
      changes.priority = value.priority;
      changes.reason = value.reason.trim();
    }
    if (value.impact !== ticket.impact) {
      changes.impact = value.impact;
    }
    if (value.urgency !== ticket.urgency) {
      changes.urgency = value.urgency;
    }
    if (tags.join('\u0000') !== ticket.tags.join('\u0000')) {
      changes.tags = tags;
    }
    if (Object.keys(changes).length === 0) {
      this.ref.close();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      this.ref.close(await firstValueFrom(this.api.update(ticket.id, changes)));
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

// ------------------------------------------------------------------------------------------ link
export interface LinkDialogData {
  ticket: TicketDetail;
}

/** Links another ticket as related or as a duplicate. The other ticket is found by number, title or description. */
@Component({
  selector: 'od-link-ticket-dialog',
  imports: [...DIALOG_IMPORTS, StatusBadgeComponent],
  template: `
    <h2 mat-dialog-title>Link a ticket</h2>
    <mat-dialog-content>
      @if (error(); as message) {
        <p class="od-error-text" role="alert">{{ message }}</p>
      }
      <mat-form-field appearance="outline">
        <mat-label>Find a ticket</mat-label>
        <input matInput [formControl]="query" placeholder="Ticket number or words from the title" autocomplete="off" />
      </mat-form-field>
      <mat-form-field appearance="outline">
        <mat-label>Relationship</mat-label>
        <mat-select [formControl]="linkType">
          <mat-option value="RELATED">Related to this ticket</mat-option>
          <mat-option value="DUPLICATE">Duplicate of this ticket</mat-option>
        </mat-select>
      </mat-form-field>
      @if (results().length === 0 && query.value.trim().length >= 2 && !searching()) {
        <p class="od-muted">No other ticket matches.</p>
      }
      <ul class="results">
        @for (r of results(); track r.id) {
          <li>
            <button type="button" class="pick" [disabled]="busy()" (click)="link(r)">
              <span class="od-mono">{{ r.ticketNumber }}</span>
              <span class="od-truncate">{{ r.title }}</span>
              <od-status [status]="r.status" [staff]="true" />
            </button>
          </li>
        }
      </ul>
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>Cancel</button>
    </mat-dialog-actions>
  `,
  styles: `
    mat-form-field { width: 100%; }
    .results { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
    .pick { all: unset; box-sizing: border-box; display: grid; grid-template-columns: 90px minmax(0, 1fr) auto; gap: 10px; align-items: center; width: 100%; padding: 8px 10px; border-radius: 8px; cursor: pointer; }
    .pick:hover, .pick:focus-visible { background: var(--od-surface-3); }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class LinkTicketDialogComponent {
  protected readonly data = inject<LinkDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<LinkTicketDialogComponent, TicketDetail>>(MatDialogRef);
  private readonly api = inject(TicketsApi);
  protected readonly query = inject(NonNullableFormBuilder).control('');
  protected readonly linkType = inject(NonNullableFormBuilder).control<TicketLinkType>('RELATED');
  protected readonly busy = signal(false);
  protected readonly searching = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly results = toSignal(
    this.query.valueChanges.pipe(
      debounceTime(300),
      map((v) => v.trim()),
      distinctUntilChanged(),
      switchMap((q) => {
        if (q.length < 2) {
          return of<TicketSummary[]>([]);
        }
        this.searching.set(true);
        return this.api.search({ q, size: 8, scope: 'ALL' }).pipe(map((page) => page.content));
      }),
      map((list) => {
        this.searching.set(false);
        const linked = new Set(this.data.ticket.relatedTickets.map((r) => r.id));
        return list.filter((t) => t.id !== this.data.ticket.id && !linked.has(t.id));
      }),
    ),
    { initialValue: [] as TicketSummary[] },
  );

  protected async link(target: TicketSummary): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      this.ref.close(await firstValueFrom(this.api.link(this.data.ticket.id, { relatedTicketId: target.id, linkType: this.linkType.value })));
    } catch (e) {
      this.error.set(toApiRequestError(e).message);
    } finally {
      this.busy.set(false);
    }
  }
}
