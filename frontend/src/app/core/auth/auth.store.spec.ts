import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { currentUser, nextRequest, signIn } from '../testing/test-helpers';
import { AuthStore } from './auth.store';

describe('AuthStore', () => {
  let store: AuthStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    store = TestBed.inject(AuthStore);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('starts signed out', () => {
    expect(store.isAuthenticated()).toBe(false);
    expect(store.user()).toBeNull();
    expect(store.primaryRole()).toBeNull();
    expect(store.roleLabel()).toBe('');
    expect(store.has('TICKET_CREATE')).toBe(false);
  });

  describe('restore', () => {
    it('loads the user of an existing session', async () => {
      const user = currentUser({ displayName: 'Sam Lead', roles: ['TEAM_LEAD'] });
      await signIn(http, store, user);
      expect(store.user()).toEqual(user);
      expect(store.isAuthenticated()).toBe(true);
      expect(store.roleLabel()).toBe('Team lead');
    });

    it('treats any failure as "not signed in" and never rejects', async () => {
      const done = store.restore();
      http.expectOne('/api/v1/auth/me').flush({ code: 'UNAUTHENTICATED' }, { status: 401, statusText: 'Unauthorized' });
      await expect(done).resolves.toBeUndefined();
      expect(store.isAuthenticated()).toBe(false);
    });

    it('forgets the user when the session has ended', async () => {
      await signIn(http, store, currentUser());
      const done = store.restore();
      http.expectOne('/api/v1/auth/me').flush(null, { status: 401, statusText: 'Unauthorized' });
      await done;
      expect(store.user()).toBeNull();
    });
  });

  describe('login', () => {
    it('fetches the CSRF cookie first, then posts the credentials', async () => {
      const done = store.login('agent@demo.example', 's3cret!');
      const csrf = await nextRequest(http, '/api/v1/auth/csrf');
      expect(csrf.request.method).toBe('GET');
      csrf.flush(null);

      const login = await nextRequest(http, '/api/v1/auth/login');
      expect(login.request.method).toBe('POST');
      expect(login.request.body).toEqual({ email: 'agent@demo.example', password: 's3cret!' });
      const user = currentUser();
      login.flush(user);

      await expect(done).resolves.toEqual(user);
      expect(store.user()).toEqual(user);
    });

    it('does not post credentials when the CSRF call fails', async () => {
      const done = store.login('a@b.test', 'x');
      (await nextRequest(http, '/api/v1/auth/csrf')).flush(null, { status: 500, statusText: 'Server Error' });
      await expect(done).rejects.toBeDefined();
      http.expectNone('/api/v1/auth/login');
      expect(store.isAuthenticated()).toBe(false);
    });

    it('stays signed out and rejects when the credentials are wrong', async () => {
      const done = store.login('a@b.test', 'wrong');
      (await nextRequest(http, '/api/v1/auth/csrf')).flush(null);
      (await nextRequest(http, '/api/v1/auth/login')).flush({ code: 'INVALID_CREDENTIALS' }, { status: 401, statusText: 'Unauthorized' });
      await expect(done).rejects.toBeDefined();
      expect(store.isAuthenticated()).toBe(false);
    });
  });

  describe('logout', () => {
    it('ends the session and forgets the profile', async () => {
      await signIn(http, store, currentUser());
      const done = store.logout();
      const request = http.expectOne('/api/v1/auth/logout');
      expect(request.request.method).toBe('POST');
      request.flush(null);
      await done;
      expect(store.isAuthenticated()).toBe(false);
    });

    it('forgets the profile even when the server cannot be reached', async () => {
      await signIn(http, store, currentUser());
      const done = store.logout();
      http.expectOne('/api/v1/auth/logout').error(new ProgressEvent('error'));
      await expect(done).rejects.toBeDefined();
      expect(store.isAuthenticated()).toBe(false);
    });
  });

  describe('changePassword', () => {
    it('posts both passwords and reloads the profile', async () => {
      await signIn(http, store, currentUser({ mustChangePassword: true }));
      expect(store.mustChangePassword()).toBe(true);

      const done = store.changePassword('Old-passw0rd!', 'New-passw0rd!!');
      const post = await nextRequest(http, '/api/v1/auth/change-password');
      expect(post.request.body).toEqual({ currentPassword: 'Old-passw0rd!', newPassword: 'New-passw0rd!!' });
      post.flush(null);
      (await nextRequest(http, '/api/v1/auth/me')).flush(currentUser({ mustChangePassword: false }));
      await done;
      expect(store.mustChangePassword()).toBe(false);
    });
  });

  describe('permissions and roles', () => {
    it('answers from the permissions the server returned', async () => {
      await signIn(http, store, currentUser({ permissions: ['TICKET_EDIT', 'KB_VIEW'] }));
      expect(store.has('TICKET_EDIT')).toBe(true);
      expect(store.has('USER_MANAGE')).toBe(false);
      expect(store.hasAny('USER_MANAGE', 'KB_VIEW')).toBe(true);
      expect(store.hasAny('USER_MANAGE', 'AUDIT_VIEW')).toBe(false);
      expect(store.hasAny()).toBe(false);
    });

    it('uses the most senior role for the dashboard and the label', async () => {
      await signIn(http, store, currentUser({ roles: ['EMPLOYEE', 'AGENT', 'TEAM_LEAD'] }));
      expect(store.primaryRole()).toBe('TEAM_LEAD');
      expect(store.hasRole('EMPLOYEE')).toBe(true);
      expect(store.hasRole('ADMIN')).toBe(false);

      await signIn(http, store, currentUser({ roles: ['AGENT', 'AUDITOR'] }));
      expect(store.primaryRole()).toBe('AUDITOR');

      await signIn(http, store, currentUser({ roles: ['EMPLOYEE', 'ADMIN'] }));
      expect(store.primaryRole()).toBe('ADMIN');
      expect(store.roleLabel()).toBe('Administrator');
    });

    it('marks a temporary password only for a signed-in user, and only once', async () => {
      store.markMustChangePassword();
      expect(store.user()).toBeNull();

      await signIn(http, store, currentUser());
      store.markMustChangePassword();
      expect(store.mustChangePassword()).toBe(true);
      const first = store.user();
      store.markMustChangePassword();
      expect(store.user()).toBe(first);
    });
  });
});
