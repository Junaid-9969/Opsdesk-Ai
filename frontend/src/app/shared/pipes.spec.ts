import { DurationPipe, PercentPipe, RelativeTimePipe, formatDuration, relativeTime } from './pipes';

const NOW = Date.parse('2026-11-18T12:00:00Z');
const ago = (ms: number) => new Date(NOW - ms).toISOString();

describe('relativeTime', () => {
  it('says "just now" for the last moments', () => {
    expect(relativeTime(ago(10_000), NOW)).toBe('just now');
  });

  it('counts minutes, hours and days', () => {
    expect(relativeTime(ago(5 * 60_000), NOW)).toBe('5 min ago');
    expect(relativeTime(ago(3 * 3_600_000), NOW)).toBe('3 h ago');
    expect(relativeTime(ago(2 * 86_400_000), NOW)).toBe('2 d ago');
  });

  it('writes out the date after a week', () => {
    expect(relativeTime(ago(30 * 86_400_000), NOW)).toMatch(/\d{4}/);
  });

  it('returns an empty string for missing or invalid input', () => {
    expect(relativeTime(null, NOW)).toBe('');
    expect(relativeTime('not a date', NOW)).toBe('');
  });

  it('does not claim "ago" for a time well in the future', () => {
    expect(relativeTime(new Date(NOW + 3_600_000).toISOString(), NOW)).not.toContain('ago');
  });

  it('is usable as a pipe', () => {
    expect(new RelativeTimePipe().transform(ago(120_000), NOW)).toBe('2 min ago');
  });
});

describe('formatDuration', () => {
  it('formats minutes, hours and days', () => {
    expect(formatDuration(45)).toBe('45 min');
    expect(formatDuration(60)).toBe('1 h');
    expect(formatDuration(135)).toBe('2 h 15 min');
    expect(formatDuration(24 * 60)).toBe('1 d');
    expect(formatDuration(3 * 24 * 60 + 4 * 60)).toBe('3 d 4 h');
  });

  it('keeps the sign of negative durations', () => {
    expect(formatDuration(-90)).toBe('-1 h 30 min');
  });

  it('shows a dash when there is no value', () => {
    expect(formatDuration(null)).toBe('–');
    expect(formatDuration(undefined)).toBe('–');
    expect(formatDuration(Number.NaN)).toBe('–');
    expect(new DurationPipe().transform(null)).toBe('–');
  });
});

describe('PercentPipe', () => {
  it('shows one decimal, or "no data"', () => {
    const pipe = new PercentPipe();
    expect(pipe.transform(93.456)).toBe('93.5%');
    expect(pipe.transform(0)).toBe('0.0%');
    expect(pipe.transform(null)).toBe('no data');
  });
});
