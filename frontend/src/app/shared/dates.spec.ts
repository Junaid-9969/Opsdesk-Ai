import { fullDateTime, shortDate, utcDate } from './dates';

describe('dates', () => {
  const noon = Date.parse('2026-11-18T12:00:00Z');

  it('utcDate counts calendar days back from today in UTC', () => {
    expect(utcDate(0, noon)).toBe('2026-11-18');
    expect(utcDate(29, noon)).toBe('2026-10-20');
  });

  it('shortDate does not shift the day with the browser time zone', () => {
    expect(shortDate('2026-03-01')).toMatch(/1/);
    expect(shortDate('2026-03-01')).toMatch(/Mar|3/);
  });

  it('shortDate returns unparseable input unchanged', () => {
    expect(shortDate('soon')).toBe('soon');
  });

  it('fullDateTime handles missing and invalid values', () => {
    expect(fullDateTime(null)).toBe('–');
    expect(fullDateTime('nonsense')).toBe('nonsense');
    expect(fullDateTime('2026-11-18T12:00:00Z')).toMatch(/2026/);
  });
});
