import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { firstValueFrom } from 'rxjs';
import { AuditEvent, AuditSearchParams } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { fileNameFrom, saveBlob } from '../../core/api/http';
import { AuthStore } from '../../core/auth/auth.store';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { loaded } from '../../core/util/loaded';
import { fullDateTime } from '../../shared/dates';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { SelectValueDirective } from '../../shared/ui/select-value';

const ACTIONS = [
  'LOGIN_SUCCEEDED', 'LOGIN_FAILED', 'LOGOUT', 'PASSWORD_CHANGED', 'USER_CREATED', 'USER_UPDATED', 'USER_ROLES_CHANGED', 'USER_PERMISSIONS_CHANGED',
  'USER_DISABLED', 'USER_ENABLED', 'USER_PASSWORD_RESET', 'TEAM_CREATED', 'TEAM_UPDATED', 'TEAM_MEMBERS_CHANGED', 'CATEGORY_CREATED', 'CATEGORY_UPDATED',
  'SLA_POLICY_CREATED', 'SLA_POLICY_UPDATED', 'CALENDAR_CREATED', 'CALENDAR_UPDATED', 'SETTING_CHANGED', 'NOTIFICATION_SETTINGS_CHANGED', 'AI_CONFIG_CHANGED',
  'KB_ARTICLE_CREATED', 'KB_ARTICLE_UPDATED', 'KB_ARTICLE_PUBLISHED', 'KB_ARTICLE_UNPUBLISHED', 'KB_ARTICLE_ARCHIVED', 'KB_ARTICLE_DELETED',
  'AUDIT_EXPORTED', 'REPORT_EXPORTED',
];
const ENTITIES = ['USER', 'TEAM', 'CATEGORY', 'TICKET', 'KB_ARTICLE', 'SLA_POLICY', 'BUSINESS_CALENDAR', 'SETTING', 'AI_CONFIG', 'NOTIFICATION_SETTING', 'AUDIT', 'REPORT', 'SESSION', 'SYSTEM'];

@Component({
  selector: 'od-audit-page',
  imports: [SelectValueDirective, MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Audit log" subtitle="Who did what, and when. Entries can be read and exported, never changed or deleted.">
        @if (canExport()) {
          <button mat-stroked-button type="button" [disabled]="exporting()" (click)="exportCsv()"><od-icon name="download" [size]="18" /> {{ exporting() ? 'Preparing…' : 'Export CSV' }}</button>
        }
      </od-page-header>

      <form class="filters od-card" role="search" aria-label="Filter the audit log" (submit)="$event.preventDefault(); apply()">
        <label class="od-filter grow">Search
          <input class="od-input" type="search" placeholder="Words in the description" [value]="draft().q" (input)="patch('q', $any($event.target).value)" maxlength="200" />
        </label>
        <label class="od-filter">Action
          <select class="od-select" [value]="draft().action" (change)="patch('action', $any($event.target).value)">
            <option value="">Any action</option>
            @for (a of actions; track a) {
              <option [value]="a">{{ a }}</option>
            }
          </select>
        </label>
        <label class="od-filter">Object
          <select class="od-select" [value]="draft().entityType" (change)="patch('entityType', $any($event.target).value)">
            <option value="">Any object</option>
            @for (e of entities; track e) {
              <option [value]="e">{{ e }}</option>
            }
          </select>
        </label>
        <label class="od-filter">From
          <input class="od-input" type="date" [value]="draft().from" (input)="patch('from', $any($event.target).value)" />
        </label>
        <label class="od-filter">To
          <input class="od-input" type="date" [value]="draft().to" (input)="patch('to', $any($event.target).value)" />
        </label>
        <div class="actions">
          <button mat-flat-button type="submit">Apply</button>
          @if (filtered()) {
            <button mat-button type="button" (click)="reset()">Clear</button>
          }
        </div>
      </form>

      @if (view.loading()) {
        <od-loading [count]="6" [height]="44" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as page) {
        @if (page.content.length === 0) {
          <div class="od-card"><od-empty icon="fact_check" title="No event matches" message="Try a wider date range or fewer filters." /></div>
        } @else {
          <div class="od-table-wrap" [class.busy]="view.busy()">
            <table class="od-table">
              <caption class="sr-only">Audit events, page {{ page.page + 1 }} of {{ page.totalPages }}</caption>
              <thead><tr><th scope="col">When</th><th scope="col">Who</th><th scope="col">Action</th><th scope="col">What happened</th><th scope="col"><span class="sr-only">Details</span></th></tr></thead>
              <tbody>
                @for (e of page.content; track e.id) {
                  <tr>
                    <td class="nowrap od-small">{{ when(e.occurredAt) }}</td>
                    <td>{{ e.actor?.displayName ?? 'System' }}</td>
                    <td><span class="od-badge">{{ e.action }}</span></td>
                    <td class="what">{{ e.summary }}</td>
                    <td class="actions"><button mat-button type="button" [attr.aria-expanded]="open() === e.id" (click)="toggle(e)">{{ open() === e.id ? 'Hide' : 'Details' }}</button></td>
                  </tr>
                  @if (open() === e.id) {
                    <tr class="detail">
                      <td colspan="5">
                        <dl class="facts">
                          <div><dt>Object</dt><dd>{{ e.entityType }}{{ e.entityId ? ' · ' + e.entityId : '' }}</dd></div>
                          @if (e.clientIp) {
                            <div><dt>Client address</dt><dd>{{ e.clientIp }}</dd></div>
                          }
                          @if (e.correlationId) {
                            <div><dt>Correlation id</dt><dd class="od-mono">{{ e.correlationId }}</dd></div>
                          }
                          @for (d of details(e); track d[0]) {
                            <div><dt>{{ d[0] }}</dt><dd>{{ d[1] }}</dd></div>
                          }
                        </dl>
                      </td>
                    </tr>
                  }
                }
              </tbody>
            </table>
          </div>
          <nav class="pager" aria-label="Pagination">
            <span class="od-muted">{{ page.totalElements }} events</span>
            <span class="od-spacer"></span>
            <button mat-stroked-button type="button" [disabled]="page.page === 0" (click)="pageNumber.set(page.page - 1)">Previous</button>
            <span class="od-small">Page {{ page.page + 1 }} of {{ page.totalPages }}</span>
            <button mat-stroked-button type="button" [disabled]="page.page + 1 >= page.totalPages" (click)="pageNumber.set(page.page + 1)">Next</button>
          </nav>
        }
      }
    </div>
  `,
  styles: `
    .filters { display: flex; flex-wrap: wrap; gap: 12px; align-items: flex-end; padding: 14px 16px; }
    .grow { flex: 1 1 220px; } .grow .od-input { width: 100%; }
    .actions { text-align: right; white-space: nowrap; display: flex; gap: 8px; justify-content: flex-end; }
    td.actions { display: table-cell; }
    .nowrap { white-space: nowrap; }
    .what { overflow-wrap: anywhere; min-width: 240px; }
    .detail td { background: var(--od-surface-2); }
    .facts { margin: 0; display: flex; flex-direction: column; gap: 6px; }
    .facts > div { display: grid; grid-template-columns: 160px minmax(0, 1fr); gap: 8px; }
    dt { color: var(--od-text-3); font-size: 12.5px; } dd { margin: 0; overflow-wrap: anywhere; }
    .busy { opacity: 0.65; }
    .pager { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AuditPageComponent {
  private readonly api = inject(AdminApi);
  private readonly auth = inject(AuthStore);
  private readonly toast = inject(ToastService);

  protected readonly actions = ACTIONS;
  protected readonly entities = ENTITIES;
  protected readonly when = fullDateTime;
  protected readonly canExport = computed(() => this.auth.has('AUDIT_EXPORT'));
  protected readonly draft = signal({ q: '', action: '', entityType: '', from: '', to: '' });
  private readonly applied = signal({ q: '', action: '', entityType: '', from: '', to: '' });
  protected readonly pageNumber = signal(0);
  protected readonly open = signal<string | null>(null);
  protected readonly exporting = signal(false);
  protected readonly filtered = computed(() => Object.values(this.applied()).some((v) => v !== ''));

  private readonly params = computed<AuditSearchParams>(() => {
    const a = this.applied();
    return {
      ...(a.q.trim() ? { q: a.q.trim() } : {}),
      ...(a.action ? { action: a.action } : {}),
      ...(a.entityType ? { entityType: a.entityType } : {}),
      ...(a.from ? { from: a.from } : {}),
      ...(a.to ? { to: a.to } : {}),
    };
  });
  protected readonly view = loaded(
    () => ({ ...this.params(), page: this.pageNumber() }),
    (p) => this.api.auditEvents({ ...p, size: 25 }),
  );

  protected patch(key: 'q' | 'action' | 'entityType' | 'from' | 'to', value: string): void {
    this.draft.update((d) => ({ ...d, [key]: value }));
  }

  protected apply(): void {
    this.applied.set({ ...this.draft() });
    this.pageNumber.set(0);
    this.open.set(null);
  }

  protected reset(): void {
    const empty = { q: '', action: '', entityType: '', from: '', to: '' };
    this.draft.set(empty);
    this.applied.set(empty);
    this.pageNumber.set(0);
  }

  protected toggle(event: AuditEvent): void {
    this.open.set(this.open() === event.id ? null : event.id);
  }

  protected details(event: AuditEvent): Array<[string, string]> {
    return Object.entries(event.details);
  }

  protected async exportCsv(): Promise<void> {
    this.exporting.set(true);
    try {
      const response = await firstValueFrom(this.api.exportAudit(this.params()));
      if (response.body) {
        saveBlob(response.body, fileNameFrom(response.headers.get('Content-Disposition'), 'audit-events.csv'));
      }
    } catch (e) {
      this.toast.error(toApiRequestError(e).message);
    } finally {
      this.exporting.set(false);
    }
  }
}
