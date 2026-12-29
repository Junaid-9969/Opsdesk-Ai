import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { firstValueFrom, map } from 'rxjs';
import { KbArticleDetail, KbArticleUpsertRequest, KbAudience } from '../../core/api/api.models';
import { KbApi } from '../../core/api/kb.api';
import { ReferenceApi } from '../../core/api/reference.api';
import { AuthStore } from '../../core/auth/auth.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { applyServerErrors, clearServerErrorOnChange } from '../../core/http/form-errors';
import { ToastService } from '../../core/ui/toast.service';
import { loaded, loadedOnce } from '../../core/util/loaded';
import { MarkdownComponent } from '../../shared/ui/markdown';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { parseTags } from '../tickets/ticket-create';

const SUMMARY_MAX = 500;
const CONTENT_MAX = 50_000;

@Component({
  selector: 'od-kb-editor',
  imports: [ReactiveFormsModule, RouterLink, MatButtonModule, MatButtonToggleModule, MatFormFieldModule, MatInputModule, MatSelectModule, PageHeaderComponent, MarkdownComponent, ErrorStateComponent, LoadingComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header [title]="id() ? 'Edit article' : 'New article'" subtitle="Write for the person who has the problem right now: short steps, in order." [back]="id() ? '/kb/' + id() : '/kb'" [backLabel]="id() ? 'Article' : 'Knowledge base'" />

      @if (id() && existing.loading()) {
        <od-loading [count]="4" [height]="56" />
      } @else if (id() && existing.error(); as err) {
        <od-error-state [message]="err.message" (retry)="existing.reload()" />
      } @else {
        <form class="od-card od-form" [formGroup]="form" (ngSubmit)="save(false)" novalidate>
          @if (error(); as message) {
            <div class="od-wide banner" role="alert">{{ message }}
              @if (conflict()) {
                <button mat-button type="button" (click)="reloadLatest()">Load their version</button>
              }
            </div>
          }
          <mat-form-field appearance="outline" class="od-wide">
            <mat-label>Title</mat-label>
            <input matInput formControlName="title" maxlength="200" autocomplete="off" />
            <mat-error>{{ form.controls.title.getError('server') ?? 'Use 5 to 200 characters.' }}</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline" class="od-wide">
            <mat-label>Summary</mat-label>
            <textarea matInput formControlName="summary" rows="2" [maxlength]="summaryMax"></textarea>
            <mat-hint align="end">{{ summaryLength() }} / {{ summaryMax }}</mat-hint>
            <mat-error>{{ form.controls.summary.getError('server') ?? 'Add a one or two line summary.' }}</mat-error>
          </mat-form-field>

          <div class="od-wide">
            <div class="row-head">
              <label class="field-label" for="content">Article</label>
              <mat-button-toggle-group [value]="mode()" (change)="mode.set($event.value)" aria-label="Editor view" hideSingleSelectionIndicator="false">
                <mat-button-toggle value="write">Write</mat-button-toggle>
                <mat-button-toggle value="preview">Preview</mat-button-toggle>
              </mat-button-toggle-group>
            </div>
            @if (mode() === 'write') {
              <mat-form-field appearance="outline" class="content">
                <textarea id="content" matInput formControlName="content" rows="16" [maxlength]="contentMax" class="mono"></textarea>
                <mat-hint>Supports # headings, lists, **bold**, *italic*, \`code\`, fenced code blocks and http(s) links.</mat-hint>
                <mat-error>{{ form.controls.content.getError('server') ?? 'Write the article.' }}</mat-error>
              </mat-form-field>
            } @else {
              <div class="preview od-card"><od-markdown [source]="content()" /></div>
            }
          </div>

          <mat-form-field appearance="outline">
            <mat-label>Category</mat-label>
            <mat-select formControlName="categoryId">
              <mat-option value="">No category</mat-option>
              @for (c of categories.data() ?? []; track c.id) {
                <mat-option [value]="c.id">{{ c.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Who can read it</mat-label>
            <mat-select formControlName="audience">
              <mat-option value="ALL">Everyone</mat-option>
              <mat-option value="STAFF">Support staff only</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline" class="od-wide">
            <mat-label>Tags</mat-label>
            <input matInput formControlName="tags" autocomplete="off" />
            <mat-hint>Separate with commas.</mat-hint>
            <mat-error>{{ form.controls.tags.getError('server') ?? 'Up to 8 tags of 2 to 30 characters.' }}</mat-error>
          </mat-form-field>
          @if (id()) {
            <mat-form-field appearance="outline" class="od-wide">
              <mat-label>What did you change? (optional)</mat-label>
              <input matInput formControlName="changeNote" maxlength="300" autocomplete="off" />
            </mat-form-field>
          }

          <div class="od-wide actions">
            <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : id() ? 'Save changes' : 'Save as draft' }}</button>
            @if (canPublish()) {
              <button mat-stroked-button type="button" [disabled]="busy()" (click)="save(true)">Save and publish</button>
            }
            <a mat-button [routerLink]="id() ? ['/kb', id()] : ['/kb']">Cancel</a>
          </div>
        </form>
      }
    </div>
  `,
  styles: `
    .banner { padding: 10px 12px; border-radius: 10px; background: var(--od-danger-bg); color: var(--od-danger); }
    .row-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; gap: 12px; flex-wrap: wrap; }
    .field-label { font-weight: 600; }
    .content { width: 100%; }
    .mono { font-family: ui-monospace, 'Cascadia Mono', Menlo, Consolas, monospace; font-size: 13px; }
    .preview { min-height: 320px; }
    .actions { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class KbEditorComponent {
  private readonly api = inject(KbApi);
  private readonly reference = inject(ReferenceApi);
  private readonly auth = inject(AuthStore);
  private readonly router = inject(Router);
  private readonly toast = inject(ToastService);

  /** Present on /kb/:id/edit, absent on /kb/new. */
  readonly id = input<string>();
  protected readonly summaryMax = SUMMARY_MAX;
  protected readonly contentMax = CONTENT_MAX;
  protected readonly categories = loadedOnce(() => this.reference.categories());
  protected readonly existing = loaded(() => this.id(), (id) => this.api.get(id));
  protected readonly canPublish = computed(() => this.auth.has('KB_PUBLISH'));

  protected readonly form = inject(NonNullableFormBuilder).group({
    title: ['', [Validators.required, Validators.minLength(5), Validators.maxLength(200)]],
    summary: ['', [Validators.required, Validators.maxLength(SUMMARY_MAX)]],
    content: ['', [Validators.required, Validators.maxLength(CONTENT_MAX)]],
    categoryId: [''],
    audience: ['ALL' as KbAudience],
    tags: [''],
    changeNote: [''],
  });
  protected readonly mode = signal<'write' | 'preview'>('write');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly conflict = signal(false);
  protected readonly content = toSignal(this.form.controls.content.valueChanges.pipe(map((v) => v)), { initialValue: '' });
  protected readonly summaryLength = toSignal(this.form.controls.summary.valueChanges.pipe(map((v) => v.length)), { initialValue: 0 });
  private baseVersion: number | null = null;
  private filled: string | null = null;

  constructor() {
    clearServerErrorOnChange(this.form);
    // fill the form once the article to edit has arrived (and again when the user chooses "load their version")
    effect(() => {
      const article = this.existing.data();
      if (article && untracked(() => this.filled) !== `${article.id}:${article.version}`) {
        untracked(() => this.fill(article));
      }
    });
  }

  private fill(article: KbArticleDetail): void {
    this.filled = `${article.id}:${article.version}`;
    this.baseVersion = article.version;
    this.conflict.set(false);
    this.error.set(null);
    this.form.setValue({
      title: article.title,
      summary: article.summary,
      content: article.content,
      categoryId: article.category?.id ?? '',
      audience: article.audience,
      tags: article.tags.join(', '),
      changeNote: '',
    });
    this.form.markAsPristine();
  }

  protected reloadLatest(): void {
    this.filled = null;
    this.existing.reload();
  }

  protected async save(publish: boolean): Promise<void> {
    if (this.busy()) {
      return;
    }
    const value = this.form.getRawValue();
    const tags = parseTags(value.tags);
    if (tags.length > 8 || tags.some((t) => t.length < 2 || t.length > 30)) {
      this.form.controls.tags.setErrors({ tags: true });
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const request: KbArticleUpsertRequest = {
      title: value.title.trim(),
      summary: value.summary.trim(),
      content: value.content,
      categoryId: value.categoryId || null,
      tags,
      audience: value.audience,
      ...(value.changeNote.trim() ? { changeNote: value.changeNote.trim() } : {}),
      ...(this.id() && this.baseVersion ? { baseVersion: this.baseVersion } : {}),
    };
    this.busy.set(true);
    this.error.set(null);
    this.conflict.set(false);
    try {
      const id = this.id();
      let saved = await firstValueFrom(id ? this.api.update(id, request) : this.api.create(request));
      if (publish) {
        saved = await firstValueFrom(this.api.publish(saved.id));
      }
      this.toast.success(publish ? 'Article saved and published' : 'Article saved');
      await this.router.navigate(['/kb', saved.id]);
    } catch (e) {
      const failure = toApiRequestError(e);
      if (failure.status === 409) {
        this.conflict.set(true);
        this.error.set('Someone else saved this article while you were editing. Load their version, then apply your changes again.');
      } else if (!applyServerErrors(this.form, failure)) {
        this.error.set(failure.message);
      }
    } finally {
      this.busy.set(false);
    }
  }
}
