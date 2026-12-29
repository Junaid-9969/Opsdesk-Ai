/** "YYYY-MM-DD" in UTC, `offsetDays` before today. The reporting periods of the backend are UTC days. */
export function utcDate(offsetDays = 0, now: number = Date.now()): string {
  return new Date(now - offsetDays * 86_400_000).toISOString().slice(0, 10);
}

/** "12 Nov" for a "YYYY-MM-DD" date, without the browser's time zone shifting it to the previous day. */
export function shortDate(isoDate: string): string {
  const parsed = new Date(`${isoDate}T00:00:00Z`);
  return Number.isNaN(parsed.getTime()) ? isoDate : parsed.toLocaleDateString(undefined, { day: 'numeric', month: 'short', timeZone: 'UTC' });
}

/** Full local date and time, for tooltips and detail views. */
export function fullDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return '–';
  }
  const parsed = new Date(iso);
  return Number.isNaN(parsed.getTime()) ? iso : parsed.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
}
