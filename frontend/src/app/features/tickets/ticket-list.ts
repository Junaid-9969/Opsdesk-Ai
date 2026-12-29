import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Params, Router, RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { ReferenceApi } from '../../core/api/reference.api';
import { TicketsApi } from '../../core/api/tickets.api';
import { Category, Priority, TeamRef, TicketStatus, TicketSummary } from '../../core/api/api.models';
import { AuthStore } from '../../core/auth/auth.store';
import { RealtimeService } from '../../core/realtime/realtime.service';
import { loaded, loadedOnce } from '../../core/util/loaded';
import { PRIORITIES, STATUS_LABELS, STATUS_ORDER, labelize } from '../../shared/labels';
import { RelativeTimePipe } from '../../shared/pipes';
import { PriorityBadgeComponent, SlaBadgeComponent, StatusBadgeComponent } from '../../shared/ui/badges';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';
import { UserChipComponent } from '../../shared/ui/user-chip';
import { PAGE_SIZES, clearedQuery, hasActiveFilters, joined, searchParamsFromQuery } from './query-state';
import { SelectValueDirective } from '../../shared/ui/select-value';

interface Column {
  label: string;
  sort?: string;
  staffOnly?: boolean;
  class?: string;
}

@Component({
  selector: 'od-ticket-list',
  imports: [SelectValueDirective, RouterLink, MatButtonModule, PageHeaderComponent, StatusBadgeComponent, PriorityBadgeComponent, SlaBadgeComponent, UserChipComponent, RelativeTimePipe, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  templateUrl: './ticket-list.html',
  styleUrl: './ticket-list.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TicketListComponent {
  private readonly api = inject(TicketsApi);
  private readonly reference = inject(ReferenceApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthStore);
  private readonly realtime = inject(RealtimeService);

  private readonly query = toSignal(this.route.queryParamMap, { requireSync: true });
  protected readonly search = computed(() => searchParamsFromQuery((key) => this.query().get(key)));
  protected readonly view = loaded(
    () => this.search(),
    (params) => this.api.search(params),
  );
  protected readonly categories = loadedOnce(() => this.reference.categories());
  protected readonly teams = signal<TeamRef[]>([]);

  protected readonly staff = computed(() => this.auth.hasAny('TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL'));
  protected readonly canCreate = computed(() => this.auth.has('TICKET_CREATE'));
  protected readonly filtersActive = computed(() => hasActiveFilters(this.search()));
  protected readonly text = signal(this.query().get('q') ?? '');

  protected readonly statusOptions: Array<{ value: string; label: string }> = [
    { value: '', label: 'Any status' },
    { value: 'open', label: 'Open (not resolved or closed)' },
    ...STATUS_ORDER.map((s: TicketStatus) => ({ value: s, label: STATUS_LABELS[s] })),
  ];
  protected readonly priorityOptions: Array<{ value: string; label: string }> = [
    { value: '', label: 'Any priority' },
    { value: 'HIGH,CRITICAL', label: 'High and critical' },
    ...PRIORITIES.map((p: Priority) => ({ value: p, label: labelize(p) })),
  ];
  protected readonly pageSizes = PAGE_SIZES;

  protected readonly columns = computed<Column[]>(() =>
    [
      { label: 'Ticket', sort: 'ticketNumber' },
      { label: 'Title' },
      { label: 'Status', sort: 'status' },
      { label: 'Priority', sort: 'priority' },
      { label: 'SLA', staffOnly: true, sort: 'resolutionDueAt' },
      { label: 'Assignee', staffOnly: true },
      { label: 'Updated', sort: 'updatedAt', class: 'od-num' },
    ].filter((c) => !c.staffOnly || this.staff()),
  );

  protected readonly statusValue = computed(() => {
    const s = this.search();
    return s.open ? 'open' : (s.status?.length === 1 ? s.status[0] : '');
  });
  protected readonly priorityValue = computed(() => joined(this.search().priority) ?? '');
  protected readonly slaValue = computed(() => {
    const s = this.search();
    return s.overdue ? 'overdue' : (s.slaState?.includes('AT_RISK') ? 'AT_RISK' : '');
  });
  protected readonly range = computed(() => {
    const page = this.view.data();
    if (!page || page.totalElements === 0) {
      return '';
    }
    const from = page.page * page.size + 1;
    return `${from}–${Math.min(page.totalElements, from + page.content.length - 1)} of ${page.totalElements}`;
  });

  constructor() {
    if (this.auth.hasAny('TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL') && this.auth.has('TEAM_VIEW')) {
      this.reference.teamDirectory().subscribe({ next: (teams) => this.teams.set(teams), error: () => this.teams.set([]) });
    }
    // keep the text box in step when the address changes (back button, "clear filters", dashboard links)
    effect(() => this.text.set(this.search().q ?? ''));
    // a ticket changed somewhere: refresh the list, so what you see is never silently stale
    const sub = this.realtime.ticketUpdates$.subscribe(() => this.view.reload());
    inject(DestroyRef).onDestroy(() => sub.unsubscribe());
  }

  protected navigate(changes: Params): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: changes, queryParamsHandling: 'merge' });
  }

  protected set(key: string, value: string): void {
    this.navigate({ [key]: value || null, page: null });
  }

  protected submitSearch(): void {
    this.navigate({ q: this.text().trim() || null, page: null });
  }

  protected setStatus(value: string): void {
    this.navigate({ open: value === 'open' ? 'true' : null, status: value && value !== 'open' ? value : null, page: null });
  }

  protected setSla(value: string): void {
    this.navigate({ overdue: value === 'overdue' ? 'true' : null, slaState: value === 'AT_RISK' ? 'AT_RISK' : null, page: null });
  }

  protected clear(): void {
    this.navigate(clearedQuery());
  }

  protected goToPage(page: number): void {
    this.navigate({ page: page === 0 ? null : page });
  }

  protected sortBy(field: string): void {
    const [current, direction] = (this.search().sort ?? '').split(',');
    const next = current === field && direction === 'desc' ? 'asc' : 'desc';
    this.navigate({ sort: `${field},${next}`, page: null });
  }

  protected ariaSort(field: string | undefined): 'ascending' | 'descending' | 'none' | null {
    if (!field) {
      return null;
    }
    const [current, direction] = (this.search().sort ?? '').split(',');
    return current === field ? (direction === 'asc' ? 'ascending' : 'descending') : 'none';
  }

  protected sortIcon(field: string | undefined): string {
    const state = this.ariaSort(field);
    return state === 'ascending' ? 'arrow_upward' : state === 'descending' ? 'arrow_downward' : 'unfold_more';
  }

  protected open(ticket: TicketSummary): void {
    void this.router.navigate(['/tickets', ticket.id]);
  }

  protected categoryList(): Category[] {
    return this.categories.data() ?? [];
  }
}
