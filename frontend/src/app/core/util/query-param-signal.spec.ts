import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { oneOf, queryParamSignal, uuid } from './query-param-signal';

const ID = '3f2a9c1e-5b7d-4e0a-9c1f-2d3e4f5a6b7c';

@Component({ selector: 'od-query-host', template: '' })
class Host {
  readonly days = queryParamSignal('days', 30, oneOf([7, 30, 90]));
  readonly team = queryParamSignal<string | null>('team', null, uuid);
}

describe('queryParamSignal', () => {
  const open = async (url: string) => {
    TestBed.configureTestingModule({ providers: [provideRouter([{ path: 'dash', component: Host }])] });
    const harness = await RouterTestingHarness.create();
    const host = await harness.navigateByUrl(url, Host);
    return { harness, host, router: TestBed.inject(Router) };
  };

  it('starts from the address', async () => {
    const { host } = await open(`/dash?days=90&team=${ID}`);
    expect(host.days()).toBe(90);
    expect(host.team()).toBe(ID);
  });

  it('uses the fallback for a missing or unacceptable value', async () => {
    const { host } = await open('/dash?days=1000&team=not-an-id');
    expect(host.days()).toBe(30);
    expect(host.team()).toBeNull();
  });

  it('does not add the fallback to the address', async () => {
    const { harness, router } = await open('/dash');
    await harness.fixture.whenStable();
    expect(router.url).toBe('/dash');
  });

  it('writes changes back without adding history entries, and removes the parameter at the fallback', async () => {
    const { harness, host, router } = await open('/dash');
    host.days.set(7);
    TestBed.tick();
    await harness.fixture.whenStable();
    expect(router.url).toBe('/dash?days=7');
    host.team.set(ID);
    TestBed.tick();
    await harness.fixture.whenStable();
    expect(router.url).toBe(`/dash?days=7&team=${ID}`);
    host.days.set(30);
    TestBed.tick();
    await harness.fixture.whenStable();
    expect(router.url).toBe(`/dash?team=${ID}`);
  });
});
