import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTabsModule } from '@angular/material/tabs';
import { debounceTime, filter, firstValueFrom } from 'rxjs';
import { AiApi } from '../../core/api/ai.api';
import { AiText, CommentVisibility, SlaClock, TicketDetail, TicketEventType, TransitionOption } from '../../core/api/api.models';
import { TicketsApi } from '../../core/api/tickets.api';
import { AuthStore } from '../../core/auth/auth.store';
import { AppConfigStore } from '../../core/config/app-config.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { RealtimeService } from '../../core/realtime/realtime.service';
import { ToastService } from '../../core/ui/toast.service';
import { loaded } from '../../core/util/loaded';
import { fullDateTime } from '../../shared/dates';
import { labelize, TICKET_TYPES } from '../../shared/labels';
import { RelativeTimePipe, formatDuration } from '../../shared/pipes';
import { PriorityBadgeComponent, SlaBadgeComponent, StatusBadgeComponent } from '../../shared/ui/badges';
import { ConfirmService } from '../../shared/ui/confirm';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { UserChipComponent } from '../../shared/ui/user-chip';
import { AssignDialogComponent, EditTicketDialogComponent, LinkTicketDialogComponent, TransitionDialogComponent } from './ticket-dialogs';

const EVENT_ICONS: Partial<Record<TicketEventType, string>> = {
  CREATED: 'add_circle',
  STATUS_CHANGED: 'swap_horiz',
  ASSIGNED: 'person_add',
  REASSIGNED: 'person_add',
  UNASSIGNED: 'person_remove',
  TEAM_CHANGED: 'groups',
  PRIORITY_CHANGED: 'flag',
  CATEGORY_CHANGED: 'category',
  FIELDS_UPDATED: 'edit',
  COMMENT_ADDED: 'chat_bubble',
  INTERNAL_NOTE_ADDED: 'sticky_note_2',
  ATTACHMENT_ADDED: 'attach_file',
  ATTACHMENT_REMOVED: 'attach_file_off',
  LINK_ADDED: 'link',
  LINK_REMOVED: 'link_off',
  SLA_WARNING: 'warning',
  SLA_BREACHED: 'error',
  SLA_PAUSED: 'pause_circle',
  SLA_RESUMED: 'play_circle',
  RESOLVED: 'task_alt',
  CLOSED: 'lock',
  AUTO_CLOSED: 'lock_clock',
  REOPENED: 'replay',
};

@Component({
  selector: 'od-ticket-detail',
  imports: [
    ReactiveFormsModule, RouterLink, MatButtonModule, MatButtonToggleModule, MatFormFieldModule, MatInputModule, MatTabsModule,
    PageHeaderComponent, StatusBadgeComponent, PriorityBadgeComponent, SlaBadgeComponent, UserChipComponent, RelativeTimePipe,
    IconComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent,
  ],
  templateUrl: './ticket-detail.html',
  styleUrl: './ticket-detail.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TicketDetailComponent {
  private readonly api = inject(TicketsApi);
  private readonly ai = inject(AiApi);
  private readonly auth = inject(AuthStore);
  private readonly dialog = inject(MatDialog);
  private readonly confirm = inject(ConfirmService);
  private readonly toast = inject(ToastService);
  private readonly realtime = inject(RealtimeService);
  protected readonly limits = inject(AppConfigStore).limits;

  /** Bound from the route (/tickets/:id). */
  readonly id = input.required<string>();

  protected readonly ticket = loaded(() => this.id(), (id) => this.api.get(id));
  protected readonly comments = loaded(() => this.id(), (id) => this.api.comments(id));
  protected readonly events = loaded(() => this.id(), (id) => this.api.events(id));
  /** Help articles for staff; works through full-text search even when no AI provider is connected. */
  protected readonly articles = loaded(
    () => {
      const t = this.ticket.data();
      return t?.actions.canUseAi ? t.id : undefined;
    },
    (id) => this.ai.kbRecommendations({ ticketId: id }),
  );
  protected readonly aiStatus = loaded(
    () => (this.ticket.data()?.actions.canUseAi ? true : undefined),
    () => this.ai.status(),
  );

  protected readonly staff = computed(() => this.auth.hasAny('TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL'));
  protected readonly isAdmin = computed(() => this.auth.has('AI_CONFIGURE'));
  protected readonly acting = signal(false);
  protected readonly posting = signal(false);
  protected readonly aiBusy = signal<'summary' | 'reply' | null>(null);
  protected readonly aiSummary = signal<AiText | null>(null);
  protected readonly aiError = signal<string | null>(null);
  protected readonly postError = signal<string | null>(null);
  protected readonly typeLabel = (type: string): string => TICKET_TYPES.find((t) => t.value === type)?.label ?? labelize(type);
  protected readonly label = labelize;
  protected readonly when = fullDateTime;
  protected readonly duration = formatDuration;

  protected readonly composer = inject(NonNullableFormBuilder).group({
    body: ['', [Validators.required, Validators.maxLength(this.limits.commentMax)]],
    visibility: ['PUBLIC' as CommentVisibility],
  });
  private commentKey: string | null = null;

  protected readonly canComment = computed(() => {
    const a = this.ticket.data()?.actions;
    return !!a && (a.canCommentPublic || a.canCommentInternal);
  });
  protected readonly canChooseVisibility = computed(() => {
    const a = this.ticket.data()?.actions;
    return !!a && a.canCommentPublic && a.canCommentInternal;
  });
  /** The requester is expected to answer: say so at the top, where it cannot be missed. */
  protected readonly awaitingYou = computed(() => {
    const t = this.ticket.data();
    return !!t && t.status === 'WAITING_FOR_USER' && t.requester.id === this.auth.user()?.id;
  });

  constructor() {
    this.composer.controls.body.valueChanges.pipe(takeUntilDestroyed()).subscribe(() => (this.commentKey = null));
    // someone changed this ticket (or a colleague commented): refresh quietly
    this.realtime.ticketUpdates$
      .pipe(
        filter((update) => update.ticketId === this.id()),
        debounceTime(300),
        takeUntilDestroyed(inject(DestroyRef)),
      )
      .subscribe(() => this.refreshAll());
  }

  protected refreshAll(): void {
    this.ticket.reload();
    this.comments.reload();
    this.events.reload();
  }

  protected eventIcon(type: TicketEventType): string {
    return EVENT_ICONS[type] ?? 'history';
  }

  protected clockText(clock: SlaClock): string {
    if (clock.metAt) {
      return `Met ${fullDateTime(clock.metAt)}`;
    }
    if (clock.breachedAt) {
      return `Breached ${fullDateTime(clock.breachedAt)}`;
    }
    if (clock.remainingMinutes === null) {
      return clock.dueAt ? `Due ${fullDateTime(clock.dueAt)}` : 'No deadline';
    }
    return clock.remainingMinutes >= 0
      ? `${formatDuration(clock.remainingMinutes)} of working time left`
      : `Overdue by ${formatDuration(-clock.remainingMinutes)} of working time`;
  }

  protected async changeStatus(ticket: TicketDetail, option: TransitionOption): Promise<void> {
    const needsInput = option.requiresComment || option.requiresResolutionSummary;
    if (!needsInput) {
      // no input needed: a short confirmation is enough, and the dialog still lets the user add a note
      const done = await firstValueFrom(
        this.dialog.open(TransitionDialogComponent, { data: { ticket, option }, width: '520px', maxWidth: '94vw' }).afterClosed(),
      );
      if (done) {
        this.afterChange(`${option.label}: done`);
      }
      return;
    }
    const updated = await firstValueFrom(
      this.dialog.open(TransitionDialogComponent, { data: { ticket, option }, width: '520px', maxWidth: '94vw' }).afterClosed(),
    );
    if (updated) {
      this.afterChange(`${ticket.ticketNumber} updated`);
    }
  }

  protected async accept(ticket: TicketDetail): Promise<void> {
    if (this.acting()) {
      return;
    }
    this.acting.set(true);
    try {
      await firstValueFrom(this.api.accept(ticket.id));
      this.afterChange('The ticket is assigned to you');
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.acting.set(false);
    }
  }

  protected async assign(ticket: TicketDetail): Promise<void> {
    const updated = await firstValueFrom(this.dialog.open(AssignDialogComponent, { data: { ticket }, width: '480px', maxWidth: '94vw' }).afterClosed());
    if (updated) {
      this.afterChange('Assignment saved');
    }
  }

  protected async edit(ticket: TicketDetail): Promise<void> {
    const updated = await firstValueFrom(this.dialog.open(EditTicketDialogComponent, { data: { ticket }, width: '560px', maxWidth: '94vw' }).afterClosed());
    if (updated) {
      this.afterChange('Changes saved');
    }
  }

  protected async linkTicket(ticket: TicketDetail): Promise<void> {
    const updated = await firstValueFrom(this.dialog.open(LinkTicketDialogComponent, { data: { ticket }, width: '520px', maxWidth: '94vw' }).afterClosed());
    if (updated) {
      this.afterChange('Ticket linked');
    }
  }

  protected async unlink(ticket: TicketDetail, relatedId: string, number: string): Promise<void> {
    const ok = await this.confirm.ask({ title: 'Remove link', message: `Remove the link between ${ticket.ticketNumber} and ${number}?`, confirmLabel: 'Remove link', danger: true });
    if (!ok) {
      return;
    }
    try {
      await firstValueFrom(this.api.unlink(ticket.id, relatedId));
      this.afterChange('Link removed');
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    }
  }

  /** Asks the AI for a summary. Nothing is saved: it is only shown here. */
  protected async summarize(ticket: TicketDetail): Promise<void> {
    this.aiBusy.set('summary');
    this.aiError.set(null);
    try {
      this.aiSummary.set(await firstValueFrom(this.ai.summarizeTicket(ticket.id)));
    } catch (e) {
      this.aiError.set(toApiRequestError(e).message);
    } finally {
      this.aiBusy.set(null);
    }
  }

  /** Puts an AI draft into the message box for the agent to edit; it is never sent automatically. */
  protected async draftReply(ticket: TicketDetail): Promise<void> {
    this.aiBusy.set('reply');
    this.aiError.set(null);
    try {
      const draft = await firstValueFrom(this.ai.suggestReply(ticket.id));
      this.composer.patchValue({ visibility: 'PUBLIC', body: draft.text.slice(0, this.limits.commentMax) });
      this.toast.success(draft.demo ? 'Demo placeholder inserted. It is not a real AI answer.' : 'AI draft inserted. Read and edit it before sending.');
    } catch (e) {
      this.aiError.set(toApiRequestError(e).message);
    } finally {
      this.aiBusy.set(null);
    }
  }

  protected async post(ticket: TicketDetail): Promise<void> {
    if (this.posting()) {
      return;
    }
    const body = this.composer.controls.body.value.trim();
    this.composer.controls.body.setValue(body, { emitEvent: false });
    if (!body || this.composer.invalid) {
      this.composer.markAllAsTouched();
      return;
    }
    const visibility: CommentVisibility = ticket.actions.canCommentPublic && ticket.actions.canCommentInternal
      ? this.composer.controls.visibility.value
      : ticket.actions.canCommentPublic ? 'PUBLIC' : 'INTERNAL';
    this.posting.set(true);
    this.postError.set(null);
    this.commentKey ??= crypto.randomUUID();
    try {
      await firstValueFrom(this.api.addComment(ticket.id, { body, visibility }, this.commentKey));
      this.composer.controls.body.reset('');
      this.commentKey = null;
      this.refreshAll();
    } catch (e) {
      const failure = toApiRequestError(e);
      this.postError.set(failure.fieldMessage('body') ?? failure.message);
    } finally {
      this.posting.set(false);
    }
  }

  private afterChange(message: string): void {
    this.toast.success(message);
    this.refreshAll();
  }
}
