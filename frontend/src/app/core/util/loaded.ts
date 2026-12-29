import { Injector, Signal, computed, inject, runInInjectionContext } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Observable } from 'rxjs';
import { ApiRequestError, toApiRequestError } from '../http/api-request-error';

/** One server-loaded value as signals, so a template can show loading, error and data without any manual wiring. */
export interface Loaded<T> {
  /** The latest value. It stays in place while a reload runs, so the page does not flash empty. */
  readonly data: Signal<T | undefined>;
  /** True until the first value (or error) arrives. */
  readonly loading: Signal<boolean>;
  /** True while any request, including a reload, is running. */
  readonly busy: Signal<boolean>;
  readonly error: Signal<ApiRequestError | null>;
  reload(): void;
}

/**
 * Loads data whenever the parameter signal changes. Call it in a field initializer (it needs an injection context).
 * Return undefined from `params` to stay idle until the inputs are ready.
 */
export function loaded<T, P>(params: () => P | undefined, load: (params: P) => Observable<T>): Loaded<T> {
  // The stream callback runs later, from an effect, where inject() is not allowed. Run the loader in the injection
  // context captured here so pages can write `loadedOnce(() => inject(SomeApi).get())`.
  const injector = inject(Injector);
  const resource = rxResource<T, P | undefined>({
    params,
    stream: ({ params: p }) => runInInjectionContext(injector, () => load(p as P)),
  });
  return {
    data: computed(() => (resource.hasValue() ? resource.value() : undefined)),
    loading: computed(() => resource.status() === 'loading'),
    busy: computed(() => resource.isLoading()),
    error: computed(() => {
      const failure = resource.error();
      return failure ? toApiRequestError(failure) : null;
    }),
    reload: () => {
      resource.reload();
    },
  };
}

/** Loads once, and again on reload(). */
export function loadedOnce<T>(load: () => Observable<T>): Loaded<T> {
  return loaded(
    () => true,
    () => load(),
  );
}
