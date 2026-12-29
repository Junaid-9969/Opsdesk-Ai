import { WritableSignal, effect, inject, signal, untracked } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';

/**
 * A signal that mirrors one query parameter of the current page. It starts from the address and writes every change
 * back (replacing the history entry), so a reload or a copied link shows the same view. The fallback is never written
 * to the address, which keeps links short.
 *
 * Call it in an injection context of a routed component (a field initialiser).
 */
export function queryParamSignal<T extends string | number | null>(
  name: string,
  fallback: T,
  parse: (raw: string) => T | null,
  serialize: (value: T) => string = (value) => String(value),
): WritableSignal<T> {
  const route = inject(ActivatedRoute);
  const router = inject(Router);
  const raw = route.snapshot.queryParamMap.get(name);
  const parsed = raw === null ? null : parse(raw);
  const state = signal<T>(parsed ?? fallback);

  effect(() => {
    const value = state();
    const wanted = value === fallback || value === null ? null : serialize(value);
    untracked(() => {
      if ((route.snapshot.queryParamMap.get(name) ?? null) !== wanted) {
        void router.navigate([], { relativeTo: route, queryParams: { [name]: wanted }, queryParamsHandling: 'merge', replaceUrl: true });
      }
    });
  });
  return state;
}

/** Parses a whole number out of a fixed list of allowed values. */
export const oneOf = (allowed: readonly number[]) => (raw: string): number | null => (allowed.includes(Number(raw)) ? Number(raw) : null);

/** Parses an id; anything that is not a UUID is ignored instead of being sent to the server. */
export const uuid = (raw: string): string | null => (/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(raw) ? raw.toLowerCase() : null);
