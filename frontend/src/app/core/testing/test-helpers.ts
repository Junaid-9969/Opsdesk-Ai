import { HttpTestingController, TestRequest } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { CurrentUser, Permission, Role } from '../api/api.models';
import { AuthStore } from '../auth/auth.store';

/** Empty page used as a route target in router-based specs. */
@Component({ selector: 'od-test-page', template: '' })
export class TestPage {}

export function currentUser(overrides: Partial<CurrentUser> = {}): CurrentUser {
  return {
    id: '8d0c6a0e-2b0b-4e53-9f7e-0f5a2f0f9a11',
    email: 'agent@demo.example',
    displayName: 'Alex Agent',
    roles: ['AGENT'] as Role[],
    permissions: ['TICKET_VIEW_TEAM', 'TICKET_EDIT', 'KB_VIEW'] as Permission[],
    teams: [],
    mustChangePassword: false,
    ...overrides,
  };
}

/** Waits until the application has issued a request for the URL, then returns it (specs do not run in a zone). */
export function nextRequest(controller: HttpTestingController, url: string): Promise<TestRequest> {
  return vi.waitFor(() => controller.expectOne(url));
}

/** Signs a user in through the real AuthStore by answering its /auth/me request. */
export async function signIn(controller: HttpTestingController, store: AuthStore, user: CurrentUser): Promise<void> {
  const done = store.restore();
  controller.expectOne('/api/v1/auth/me').flush(user);
  await done;
}
