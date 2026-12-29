import { STATUS_LABELS, enumCounts, labelize, statusCounts } from './labels';

describe('labels', () => {
  it('labelize turns enum names into words', () => {
    expect(labelize('WAITING_FOR_USER')).toBe('Waiting for user');
    expect(labelize('HIGH')).toBe('High');
  });

  it('statusCounts uses the status labels shown everywhere else', () => {
    const rows = statusCounts([
      { label: 'IN_PROGRESS', count: 4 },
      { label: 'NEW', count: 1 },
    ]);
    expect(rows).toEqual([
      { label: STATUS_LABELS.IN_PROGRESS, count: 4 },
      { label: STATUS_LABELS.NEW, count: 1 },
    ]);
  });

  it('enumCounts labels enum values and keeps the counts', () => {
    expect(enumCounts([{ label: 'CRITICAL', count: 2 }])).toEqual([{ label: 'Critical', count: 2 }]);
  });
});
