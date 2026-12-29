import { Params } from '@angular/router';
import { Priority, TicketSearchParams, TicketStatus, TicketType } from '../../core/api/api.models';

export const DEFAULT_PAGE_SIZE = 25;
export const DEFAULT_SORT = 'updatedAt,desc';
export const PAGE_SIZES = [10, 25, 50];

const STATUSES: TicketStatus[] = ['NEW', 'TRIAGED', 'IN_PROGRESS', 'WAITING_FOR_USER', 'REOPENED', 'RESOLVED', 'CLOSED'];
const PRIORITY_VALUES: Priority[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
const SCOPES = ['MY_REQUESTS', 'ASSIGNED_TO_ME', 'MY_TEAMS', 'ALL'] as const;
const SORT_FIELDS = ['createdAt', 'updatedAt', 'priority', 'status', 'ticketNumber', 'resolutionDueAt'];
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

type Read = (key: string) => string | null;

function list<T extends string>(value: string | null, allowed: readonly T[]): T[] {
  return (value ?? '')
    .split(',')
    .map((part) => part.trim().toUpperCase())
    .filter((part): part is T => (allowed as readonly string[]).includes(part));
}

function integer(value: string | null, fallback: number, min: number, max: number): number {
  const parsed = Number.parseInt(value ?? '', 10);
  return Number.isFinite(parsed) ? Math.min(max, Math.max(min, parsed)) : fallback;
}

/** Normalises a sort such as "priority,asc"; unknown fields fall back to the default. */
export function normalizeSort(value: string | null): string {
  const [field, direction] = (value ?? '').split(',');
  if (!field || !SORT_FIELDS.includes(field)) {
    return DEFAULT_SORT;
  }
  return `${field},${direction === 'asc' ? 'asc' : 'desc'}`;
}

/**
 * The filters of the ticket list live in the address bar, so a filtered list can be bookmarked, shared and reached from a
 * dashboard tile. Only known values pass; anything else is ignored instead of being sent to the server.
 */
export function searchParamsFromQuery(read: Read): TicketSearchParams {
  const params: TicketSearchParams = {
    page: integer(read('page'), 0, 0, 100_000),
    size: integer(read('size'), DEFAULT_PAGE_SIZE, 1, 100),
    sort: normalizeSort(read('sort')),
  };
  const q = (read('q') ?? '').trim();
  if (q) {
    params.q = q.slice(0, 200);
  }
  const status = list(read('status'), STATUSES);
  if (status.length > 0) {
    params.status = status;
  }
  const priority = list(read('priority'), PRIORITY_VALUES);
  if (priority.length > 0) {
    params.priority = priority;
  }
  const scope = list(read('scope'), SCOPES)[0];
  if (scope) {
    params.scope = scope;
  }
  const assignment = list(read('assignment'), ['UNASSIGNED', 'ASSIGNED'] as const)[0];
  if (assignment) {
    params.assignment = assignment;
  }
  const sla = list(read('slaState'), ['AT_RISK', 'BREACHED'] as const);
  if (sla.length > 0) {
    params.slaState = sla;
  }
  const type = list(read('ticketType'), ['INCIDENT', 'SERVICE_REQUEST'] as const)[0] as TicketType | undefined;
  if (type) {
    params.ticketType = type;
  }
  for (const key of ['categoryId', 'teamId', 'assigneeId'] as const) {
    const value = read(key);
    if (value && UUID.test(value)) {
      params[key] = value;
    }
  }
  if (read('overdue') === 'true') {
    params.overdue = true;
  }
  if (read('open') === 'true') {
    params.open = true;
  }
  return params;
}

/** True when anything besides paging and sorting narrows the list. */
export function hasActiveFilters(params: TicketSearchParams): boolean {
  const { page: _page, size: _size, sort: _sort, ...rest } = params;
  return Object.values(rest).some((value) => value !== undefined && value !== false);
}

/** Query-string value for a list filter that may hold several values. */
export function joined(values: readonly string[] | undefined): string | null {
  return values && values.length > 0 ? values.join(',') : null;
}

/** Clears every filter, keeping the page size and sort. */
export function clearedQuery(): Params {
  const reset: Params = {};
  for (const key of ['q', 'status', 'priority', 'scope', 'assignment', 'slaState', 'ticketType', 'categoryId', 'teamId', 'assigneeId', 'overdue', 'open', 'page']) {
    reset[key] = null;
  }
  return reset;
}
