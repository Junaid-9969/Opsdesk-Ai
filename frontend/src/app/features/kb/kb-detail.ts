import { ChangeDetectionStrategy, Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { firstValueFrom } from 'rxjs';
import { KbArticleDetail, KbFeedbackResult } from '../../core/api/api.models';
import { KbApi } from '../../core/api/kb.api';
import { AuthStore } from '../../core/auth/auth.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { loaded } from '../../core/util/loaded';
import { fullDateTime } from '../../shared/dates';
import { labelize } from '../../shared/labels';
import { RelativeTimePipe } from '../../shared/pipes';
import { ConfirmService } from '../../shared/ui/confirm';
import { IconComponent } from '../../shared/ui/icon';
import { MarkdownComponent } from '../../shared/ui/markdown';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

@Component({
  selector: 'od-kb-detail',
  imports: [RouterLink, MatButtonModule, PageHeaderComponent, MarkdownComponent, IconComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, RelativeTimePipe],
  template: `
    <div class="od-page od-stack">
      @if (article.loading()) {
        <od-loading [count]="4" [height]="56" />
      } @else if (article.error(); as err) {
        @if (err.status === 404) {
          <od-empty icon="search_off" title="Article not found" message="It may have been removed, or it is not published yet.">
            <a mat-flat-button routerLink="/kb">Back to the knowledge base</a>
          </od-empty>
        } @else {
          <od-error-state [message]="err.message" (retry)="article.reload()" />
        }
      } @else if (view(); as a) {
        <od-page-header [title]="a.title" [subtitle]="a.summary" back="/kb" backLabel="Knowledge base">
          @if (a.actions.canEdit) {
            <a mat-stroked-button [routerLink]="['/kb', a.id, 'edit']"><od-icon name="edit" [size]="18" /> Edit</a>
          }
          @if (a.actions.canPublish && a.status !== 'PUBLISHED') {
            <button mat-flat-button type="button" [disabled]="busy()" (click)="act('publish')">Publish</button>
          }
          @if (a.actions.canPublish && a.status === 'PUBLISHED') {
            <button mat-stroked-button type="button" [disabled]="busy()" (click)="act('unpublish')">Unpublish</button>
          }
          @if (a.actions.canArchive && a.status !== 'ARCHIVED') {
            <button mat-stroked-button type="button" [disabled]="busy()" (click)="act('archive')">Archive</button>
          }
          @if (a.actions.canDelete) {
            <button mat-button type="button" class="danger" [disabled]="busy()" (click)="remove(a)">Delete</button>
          }
        </od-page-header>

        <div class="badges">
          @if (a.status !== 'PUBLISHED') {
            <span class="od-badge" [class.od-badge--warning]="a.status === 'DRAFT'">{{ label(a.status) }}</span>
          }
          @if (a.audience === 'STAFF') {
            <span class="od-badge od-badge--info">Staff only</span>
          }
          @if (a.category) {
            <span class="od-chip">{{ a.category.name }}</span>
          }
          @for (tag of a.tags; track tag) {
            <span class="od-chip">{{ tag }}</span>
          }
        </div>

        <div class="layout">
          <article class="od-card" aria-label="Article">
            <od-markdown [source]="a.content" />
          </article>
          <aside class="od-stack">
            @if (a.status === 'PUBLISHED') {
              <section class="od-card" aria-labelledby="fb-h">
                <h2 id="fb-h">Was this helpful?</h2>
                <div class="feedback">
                  <button mat-stroked-button type="button" [class.chosen]="feedback().mine === 'HELPFUL'" [attr.aria-pressed]="feedback().mine === 'HELPFUL'" [disabled]="busy()" (click)="vote(true)"><od-icon name="thumb_up" [size]="18" /> Yes · {{ feedback().up }}</button>
                  <button mat-stroked-button type="button" [class.chosen]="feedback().mine === 'NOT_HELPFUL'" [attr.aria-pressed]="feedback().mine === 'NOT_HELPFUL'" [disabled]="busy()" (click)="vote(false)"><od-icon name="thumb_down" [size]="18" /> No · {{ feedback().down }}</button>
                </div>
                <p class="od-muted od-small">Still stuck? <a routerLink="/tickets/new">Create a ticket</a>.</p>
              </section>
            }
            <section class="od-card" aria-labelledby="info-h">
              <h2 id="info-h">About this article</h2>
              <dl class="facts">
                <div><dt>Author</dt><dd>{{ a.author.displayName }}</dd></div>
                <div><dt>Updated</dt><dd [title]="when(a.updatedAt)">{{ a.updatedAt | relTime }}</dd></div>
                @if (a.publishedAt) {
                  <div><dt>Published</dt><dd>{{ when(a.publishedAt) }}</dd></div>
                }
                <div><dt>Version</dt><dd>{{ a.version }}</dd></div>
              </dl>
            </section>
            @if (a.related.length > 0) {
              <section class="od-card" aria-labelledby="rel-h">
                <h2 id="rel-h">Related articles</h2>
                <ul class="related">
                  @for (r of a.related; track r.id) {
                    <li><a [routerLink]="['/kb', r.id]">{{ r.title }}</a></li>
                  }
                </ul>
              </section>
            }
          </aside>
        </div>
      }
    </div>
  `,
  styles: `
    .badges { display: flex; flex-wrap: wrap; gap: 8px; margin-top: -8px; }
    .layout { display: grid; grid-template-columns: minmax(0, 1fr) 320px; gap: 20px; align-items: start; }
    @media (max-width: 1000px) { .layout { grid-template-columns: minmax(0, 1fr); } }
    .feedback { display: flex; gap: 8px; flex-wrap: wrap; margin: 4px 0 10px; }
    .chosen { --mat-button-outlined-container-shape: 8px; background: var(--od-primary-soft); border-color: var(--od-primary); }
    .facts { margin: 0; display: flex; flex-direction: column; gap: 8px; }
    .facts > div { display: grid; grid-template-columns: 90px 1fr; gap: 8px; }
    dt { color: var(--od-text-3); font-size: 12.5px; } dd { margin: 0; }
    .related { margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 6px; }
    .danger { color: var(--od-danger); }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class KbDetailComponent {
  private readonly api = inject(KbApi);
  private readonly auth = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);
  private readonly confirm = inject(ConfirmService);

  readonly id = input.required<string>();
  protected readonly article = loaded(() => this.id(), (id) => this.api.get(id));
  protected readonly busy = signal(false);
  protected readonly label = labelize;
  protected readonly when = fullDateTime;
  /** Votes the user cast on this page replace the numbers that came with the article. */
  private readonly voted = signal<KbFeedbackResult | null>(null);

  protected readonly view = computed<KbArticleDetail | undefined>(() => this.article.data());
  protected readonly feedback = computed(() => {
    const result = this.voted();
    const a = this.article.data();
    return {
      up: result?.helpfulCount ?? a?.helpfulCount ?? 0,
      down: result?.notHelpfulCount ?? a?.notHelpfulCount ?? 0,
      mine: result ? result.myFeedback : (a?.myFeedback ?? null),
    };
  });

  protected async vote(helpful: boolean): Promise<void> {
    if (this.busy() || !this.auth.has('KB_VIEW')) {
      return;
    }
    this.busy.set(true);
    try {
      this.voted.set(await firstValueFrom(this.api.feedback(this.id(), helpful)));
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.busy.set(false);
    }
  }

  protected async act(action: 'publish' | 'unpublish' | 'archive'): Promise<void> {
    this.busy.set(true);
    try {
      await firstValueFrom(this.api[action](this.id()));
      this.toast.success(action === 'publish' ? 'Article published' : action === 'unpublish' ? 'Article unpublished' : 'Article archived');
      this.article.reload();
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.busy.set(false);
    }
  }

  protected async remove(article: KbArticleDetail): Promise<void> {
    const ok = await this.confirm.ask({ title: 'Delete article', message: `Delete "${article.title}" for good? This cannot be undone.`, confirmLabel: 'Delete', danger: true });
    if (!ok) {
      return;
    }
    this.busy.set(true);
    try {
      await firstValueFrom(this.api.remove(article.id));
      this.toast.success('Article deleted');
      await this.router.navigate(['/kb']);
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.busy.set(false);
    }
  }
}
