import { Injectable, Injector, inject, runInInjectionContext, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Observable, Subject, of, throwError } from 'rxjs';
import { ApiRequestError } from '../http/api-request-error';
import { loaded, loadedOnce } from './loaded';

@Injectable({ providedIn: 'root' })
class DemoApi {
  get(id: number): Observable<string> {
    return of(`item ${id}`);
  }
}

const inContext = <T>(factory: () => T): T => runInInjectionContext(TestBed.inject(Injector), factory);
const flush = async (): Promise<void> => {
  TestBed.tick();
  await new Promise((resolve) => setTimeout(resolve));
  TestBed.tick();
};

describe('loaded / loadedOnce', () => {
  it('lets the loader call inject(), because it runs later inside an effect', async () => {
    const view = inContext(() => loadedOnce(() => inject(DemoApi).get(7)));
    expect(view.loading()).toBe(true);
    await flush();
    expect(view.error()).toBeNull();
    expect(view.data()).toBe('item 7');
    expect(view.loading()).toBe(false);
  });

  it('loads again when the parameter changes and stays idle while it is undefined', async () => {
    const id = signal<number | undefined>(undefined);
    const view = inContext(() => loaded(() => id(), (value) => inject(DemoApi).get(value)));
    await flush();
    expect(view.data()).toBeUndefined();
    id.set(1);
    await flush();
    expect(view.data()).toBe('item 1');
    id.set(2);
    await flush();
    expect(view.data()).toBe('item 2');
  });

  it('turns a failure into an ApiRequestError and keeps working after reload()', async () => {
    let fail = true;
    const view = inContext(() => loadedOnce(() => (fail ? throwError(() => new ApiRequestError(500, 'INTERNAL_ERROR', 'Server problem.')) : of('fine'))));
    await flush();
    expect(view.error()?.message).toBe('Server problem.');
    expect(view.data()).toBeUndefined();

    fail = false;
    view.reload();
    await flush();
    expect(view.error()).toBeNull();
    expect(view.data()).toBe('fine');
  });

  it('keeps the old value on screen while a reload runs', async () => {
    const answers: Subject<string>[] = [];
    const view = inContext(() => loadedOnce(() => {
      const next = new Subject<string>();
      answers.push(next);
      return next;
    }));
    await flush();
    answers[0]!.next('first');
    answers[0]!.complete();
    await flush();
    expect(view.data()).toBe('first');

    view.reload();
    await flush();
    expect(view.busy()).toBe(true);
    expect(view.data()).toBe('first');
    answers[1]!.next('second');
    answers[1]!.complete();
    await flush();
    expect(view.data()).toBe('second');
    expect(view.busy()).toBe(false);
  });
});
