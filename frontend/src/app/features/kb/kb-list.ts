import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { KbSearchParams, KbStatus } from '../../core/api/api.models';
import { KbApi } from '../../core/api/kb.api';
import { ReferenceApi } from '../../core/api/reference.api';
import { AuthStore } from '../../core/auth/auth.store';
import { loaded, loadedOnce } from '../../core/util/loaded';
import { labelize } from '../../shared/labels';
import { RelativeTimePipe } from '../../shared/pipes';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { SelectValueDirective } from '../../shared/ui/select-value';

const PAGE_SIZE = 12;
const STATUSES: KbStatus[] = ['PUBLISHED', 'DRAFT', 'ARCHIVED'];
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

@Component({
  selector: 'od-kb-list',
  imports: [SelectValueDirective, RouterLink, MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent, RelativeTimePipe],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Knowledge base" subtitle="Step-by-step answers to common problems. Search before you open a ticket.">
        @if (canEdit()) {
          <a mat-flat-button routerLink="/kb/new"><od-icon name="add" [size]="18" /> New article</a>
        }
      </od-page-header>

      <form class="filters od-card" role="search" aria-label="Search articles" (submit)="$event.preventDefault(); submit()">
        <label class="od-filter grow">Search
          <input class="od-input" type="search" placeholder="What are you trying to solve?" [value]="text()" (input)="text.set($any($event.target).value)" maxlength="200" />
        </label>
        <label class="od-filter">Category
          <select class="od-select" [value]="params().categoryId ?? ''" (change)="set('categoryId', $any($event.target).value)">
            <option value="">All categories</option>
            @for (c of categories.data() ?? []; track c.id) {
              <option [value]="c.id">{{ c.name }}</option>
            }
          </select>
        </label>
        @if (canEdit()) {
          <label class="od-filter">Status
            <select class="od-select" [value]="params().status ?? ''" (change)="set('status', $any($event.target).value)">
              <option value="">Published</option>
              <option value="DRAFT">Drafts</option>
              <option value="ARCHIVED">Archived</option>
            </select>
          </label>
          <label class="check"><input type="checkbox" [checked]="params().mine === true" (change)="set('mine', $any($event.target).checked ? 'true' : '')" /> Only mine</label>
        }
        <div class="actions">
          <button mat-flat-button type="submit">Search</button>
          @if (filtered()) {
            <button mat-button type="button" (click)="clear()">Clear</button>
          }
        </div>
      </form>

      @if (view.loading()) {
        <od-loading [count]="4" [height]="90" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as page) {
        @if (page.content.length === 0) {
          <div class="od-card">
            <od-empty icon="menu_book" [title]="filtered() ? 'No article matches' : 'No articles yet'" [message]="filtered() ? 'Try other words, or clear the filters.' : 'Published articles appear here.'">
              @if (filtered()) {
                <button mat-stroked-button type="button" (click)="clear()">Clear filters</button>
              } @else if (canEdit()) {
                <a mat-flat-button routerLink="/kb/new">Write the first article</a>
              }
            </od-empty>
          </div>
        } @else {
          <ul class="cards">
            @for (a of page.content; track a.id) {
              <li class="od-card card">
                <div class="c-top">
                  <a class="c-title" [routerLink]="['/kb', a.id]">{{ a.title }}</a>
                  @if (a.status !== 'PUBLISHED') {
                    <span class="od-badge" [class.od-badge--warning]="a.status === 'DRAFT'">{{ label(a.status) }}</span>
                  }
                  @if (a.audience === 'STAFF') {
                    <span class="od-badge od-badge--info">Staff only</span>
                  }
                </div>
                <p class="c-text">{{ a.excerpt || a.summary }}</p>
                <div class="c-foot od-muted od-small">
                  @if (a.category) {
                    <span>{{ a.category.name }}</span>
                  }
                  <span [title]="a.updatedAt">Updated {{ a.updatedAt | relTime }}</span>
                  @if (a.helpfulCount > 0) {
                    <span><od-icon name="thumb_up" [size]="14" /> {{ a.helpfulCount }}</span>
                  }
                  @for (tag of a.tags; track tag) {
                    <span class="od-chip">{{ tag }}</span>
                  }
                </div>
              </li>
            }
          </ul>
          <nav class="pager" aria-label="Pagination">
            <span class="od-muted">{{ page.totalElements }} {{ page.totalElements === 1 ? 'article' : 'articles' }}</span>
            <span class="od-spacer"></span>
            <button mat-stroked-button type="button" [disabled]="page.page === 0" (click)="goToPage(page.page - 1)">Previous</button>
            <span class="od-small">Page {{ page.page + 1 }} of {{ page.totalPages }}</span>
            <button mat-stroked-button type="button" [disabled]="page.page + 1 >= page.totalPages" (click)="goToPage(page.page + 1)">Next</button>
          </nav>
        }
      }
    </div>
  `,
  styles: `
    .filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: flex-end; padding: 14px 16px; }
    .grow { flex: 1 1 260px; } .grow .od-input { width: 100%; }
    .check { display: flex; align-items: center; gap: 6px; height: 36px; font-size: 13px; }
    .actions { display: flex; gap: 8px; }
    .cards { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(340px, 1fr)); gap: 16px; }
    .card { display: flex; flex-direction: column; gap: 8px; }
    .c-top { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
    .c-title { font-size: 16px; font-weight: 600; color: var(--od-text); }
    .c-title:hover { color: var(--od-primary); }
    .c-text { color: var(--od-text-2); display: -webkit-box; -webkit-line-clamp: 3; line-clamp: 3; -webkit-box-orient: vertical; overflow: hidden; }
    .c-foot { display: flex; flex-wrap: wrap; gap: 6px 14px; align-items: center; margin-top: auto; }
    .pager { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class KbListComponent {
  private readonly api = inject(KbApi);
  private readonly reference = inject(ReferenceApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthStore);

  private readonly query = toSignal(this.route.queryParamMap, { requireSync: true });
  protected readonly canEdit = computed(() => this.auth.has('KB_EDIT'));
  protected readonly label = labelize;
  protected readonly categories = loadedOnce(() => this.reference.categories());
  protected readonly text = signal(this.query().get('q') ?? '');

  protected readonly params = computed<KbSearchParams>(() => {
    const q = this.query();
    const page = Number.parseInt(q.get('page') ?? '', 10);
    const params: KbSearchParams = { page: Number.isFinite(page) && page > 0 ? page : 0, size: PAGE_SIZE };
    const text = (q.get('q') ?? '').trim();
    if (text) {
      params.q = text.slice(0, 200);
    }
    const category = q.get('categoryId');
    if (category && UUID.test(category)) {
      params.categoryId = category;
    }
    const status = q.get('status') as KbStatus | null;
    if (this.canEdit() && status && STATUSES.includes(status)) {
      params.status = status;
    }
    if (this.canEdit() && q.get('mine') === 'true') {
      params.mine = true;
    }
    return params;
  });
  protected readonly filtered = computed(() => {
    const { page: _p, size: _s, ...rest } = this.params();
    return Object.keys(rest).length > 0;
  });
  protected readonly view = loaded(
    () => this.params(),
    (p) => this.api.search(p),
  );

  constructor() {
    effect(() => this.text.set(this.params().q ?? ''));
  }

  private navigate(changes: Params): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: changes, queryParamsHandling: 'merge' });
  }

  protected submit(): void {
    this.navigate({ q: this.text().trim() || null, page: null });
  }

  protected set(key: string, value: string): void {
    this.navigate({ [key]: value || null, page: null });
  }

  protected clear(): void {
    this.navigate({ q: null, categoryId: null, status: null, mine: null, page: null });
  }

  protected goToPage(page: number): void {
    this.navigate({ page: page === 0 ? null : page });
  }
}
