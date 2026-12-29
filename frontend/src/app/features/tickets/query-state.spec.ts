import { DEFAULT_SORT, clearedQuery, hasActiveFilters, joined, normalizeSort, searchParamsFromQuery } from './query-state';

const reader = (values: Record<string, string>) => (key: string) => values[key] ?? null;
const UUID = '3f2a9c1e-5b7d-4e0a-9c1f-2d3e4f5a6b7c';

describe('ticket list query state', () => {
  it('uses defaults for an empty address', () => {
    expect(searchParamsFromQuery(reader({}))).toEqual({ page: 0, size: 25, sort: DEFAULT_SORT });
  });

  it('reads known filters, ignoring case', () => {
    const params = searchParamsFromQuery(reader({ status: 'new,in_progress', priority: 'high,critical', scope: 'my_teams', assignment: 'unassigned', overdue: 'true', open: 'true', q: '  vpn  ', categoryId: UUID }));
    expect(params.status).toEqual(['NEW', 'IN_PROGRESS']);
    expect(params.priority).toEqual(['HIGH', 'CRITICAL']);
    expect(params.scope).toBe('MY_TEAMS');
    expect(params.assignment).toBe('UNASSIGNED');
    expect(params.overdue).toBe(true);
    expect(params.open).toBe(true);
    expect(params.q).toBe('vpn');
    expect(params.categoryId).toBe(UUID);
  });

  it('drops unknown values instead of sending them to the server', () => {
    const params = searchParamsFromQuery(reader({ status: 'BOGUS,NEW', priority: 'URGENT', scope: 'EVERYTHING', categoryId: 'not-a-uuid', teamId: "1' OR '1'='1", overdue: 'yes', sort: 'password,asc' }));
    expect(params.status).toEqual(['NEW']);
    expect(params.priority).toBeUndefined();
    expect(params.scope).toBeUndefined();
    expect(params.categoryId).toBeUndefined();
    expect(params.teamId).toBeUndefined();
    expect(params.overdue).toBeUndefined();
    expect(params.sort).toBe(DEFAULT_SORT);
  });

  it('keeps page and size inside sane bounds', () => {
    expect(searchParamsFromQuery(reader({ page: '-4', size: '9999' }))).toMatchObject({ page: 0, size: 100 });
    expect(searchParamsFromQuery(reader({ page: 'x', size: '0' }))).toMatchObject({ page: 0, size: 1 });
    expect(searchParamsFromQuery(reader({ page: '3', size: '50' }))).toMatchObject({ page: 3, size: 50 });
  });

  it('limits the search text', () => {
    expect(searchParamsFromQuery(reader({ q: 'x'.repeat(500) })).q).toHaveLength(200);
  });

  it('normalizeSort accepts known fields only', () => {
    expect(normalizeSort('createdAt,asc')).toBe('createdAt,asc');
    expect(normalizeSort('priority')).toBe('priority,desc');
    expect(normalizeSort('createdAt,sideways')).toBe('createdAt,desc');
    expect(normalizeSort('drop table')).toBe(DEFAULT_SORT);
    expect(normalizeSort(null)).toBe(DEFAULT_SORT);
  });

  it('knows whether anything narrows the list', () => {
    expect(hasActiveFilters(searchParamsFromQuery(reader({ page: '2', sort: 'createdAt,asc' })))).toBe(false);
    expect(hasActiveFilters(searchParamsFromQuery(reader({ q: 'vpn' })))).toBe(true);
    expect(hasActiveFilters(searchParamsFromQuery(reader({ overdue: 'true' })))).toBe(true);
  });

  it('joined and clearedQuery build the address parts', () => {
    expect(joined(['HIGH', 'CRITICAL'])).toBe('HIGH,CRITICAL');
    expect(joined([])).toBeNull();
    expect(joined(undefined)).toBeNull();
    expect(clearedQuery()).toMatchObject({ q: null, status: null, priority: null, page: null });
    expect(clearedQuery()).not.toHaveProperty('sort');
  });
});
