import { Pipe, PipeTransform } from '@angular/core';

/** "5 min ago", "3 h ago", "2 d ago"; older dates are written out. The exact time belongs in a tooltip. */
@Pipe({ name: 'relTime' })
export class RelativeTimePipe implements PipeTransform {
  transform(value: string | null | undefined, now: number = Date.now()): string {
    return relativeTime(value, now);
  }
}

export function relativeTime(value: string | null | undefined, now: number = Date.now()): string {
  if (!value) {
    return '';
  }
  const then = Date.parse(value);
  if (Number.isNaN(then)) {
    return '';
  }
  const seconds = Math.round((now - then) / 1000);
  if (seconds < -60) {
    return new Date(then).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
  }
  if (seconds < 45) {
    return 'just now';
  }
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) {
    return `${minutes} min ago`;
  }
  const hours = Math.round(minutes / 60);
  if (hours < 24) {
    return `${hours} h ago`;
  }
  const days = Math.round(hours / 24);
  if (days < 8) {
    return `${days} d ago`;
  }
  return new Date(then).toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
}

/** Minutes as "45 min", "2 h 15 min", "3 d 4 h". Null and NaN become an en dash. */
@Pipe({ name: 'duration' })
export class DurationPipe implements PipeTransform {
  transform(minutes: number | null | undefined): string {
    return formatDuration(minutes);
  }
}

export function formatDuration(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined || Number.isNaN(minutes)) {
    return '–';
  }
  const sign = minutes < 0 ? '-' : '';
  const total = Math.round(Math.abs(minutes));
  if (total < 60) {
    return `${sign}${total} min`;
  }
  const hours = Math.floor(total / 60);
  const rest = total % 60;
  if (hours < 24) {
    return rest ? `${sign}${hours} h ${rest} min` : `${sign}${hours} h`;
  }
  const days = Math.floor(hours / 24);
  const remainderHours = hours % 24;
  return remainderHours ? `${sign}${days} d ${remainderHours} h` : `${sign}${days} d`;
}

/** Percent with one decimal, or "no data" when there is nothing to measure. */
@Pipe({ name: 'percent1' })
export class PercentPipe implements PipeTransform {
  transform(value: number | null | undefined): string {
    return value === null || value === undefined ? 'no data' : `${value.toFixed(1)}%`;
  }
}
