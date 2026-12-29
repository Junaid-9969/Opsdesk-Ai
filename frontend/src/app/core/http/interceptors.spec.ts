import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthStore } from '../auth/auth.store';
import { TestPage, currentUser, nextRequest, signIn } from '../testing/test-helpers';
import { ApiRequestError } from './api-request-error';
import { apiErrorInterceptor } from './interceptors';

describe('apiErrorInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let router: Router;
  let auth: AuthStore;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', component: TestPage },
          { path: 'change-password', component: TestPage },
          { path: 'tickets', component: TestPage },
          { path: 'dashboard', component: TestPage },
        ]),
        provideHttpClient(withInterceptors([apiErrorInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    auth = TestBed.inject(AuthStore);
    await signIn(backend, auth, currentUser());
    await router.navigateByUrl('/tickets?status=NEW');
  });

  afterEach(() => backend.verify());

  const fail = (promise: Promise<unknown>): Promise<ApiRequestError> =>
    promise.then(
      () => {
        throw new Error('the request should have failed');
      },
      (error: unknown) => error as ApiRequestError,
    );

  it('passes successful responses through', async () => {
    const result = firstValueFrom(http.get<{ ok: boolean }>('/api/v1/tickets'));
    backend.expectOne('/api/v1/tickets').flush({ ok: true });
    await expect(result).resolves.toEqual({ ok: true });
    expect(router.url).toBe('/tickets?status=NEW');
  });

  it('turns failures into ApiRequestError with the server code and message', async () => {
    const result = fail(firstValueFrom(http.get('/api/v1/tickets')));
    backend.expectOne('/api/v1/tickets').flush({ code: 'FORBIDDEN', message: 'Not allowed.' }, { status: 403, statusText: 'Forbidden' });
    const error = await result;
    expect(error).toBeInstanceOf(ApiRequestError);
    expect(error.status).toBe(403);
    expect(error.code).toBe('FORBIDDEN');
    expect(error.message).toBe('Not allowed.');
    expect(router.url).toBe('/tickets?status=NEW');
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('on 401 forgets the user and sends them to sign in, remembering the page', async () => {
    const result = fail(firstValueFrom(http.get('/api/v1/tickets')));
    backend.expectOne('/api/v1/tickets').flush({ code: 'UNAUTHENTICATED' }, { status: 401, statusText: 'Unauthorized' });
    await result;
    expect(auth.isAuthenticated()).toBe(false);
    await vi.waitFor(() => expect(router.url.startsWith('/login')).toBe(true));
    const tree = router.parseUrl(router.url);
    expect(tree.queryParams['returnUrl']).toBe('/tickets?status=NEW');
    expect(tree.queryParams['expired']).toBe('1');
  });

  it('does not redirect again when the user is already on the sign-in page', async () => {
    await router.navigateByUrl('/login');
    const result = fail(firstValueFrom(http.get('/api/v1/tickets')));
    backend.expectOne('/api/v1/tickets').flush(null, { status: 401, statusText: 'Unauthorized' });
    await result;
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(router.url).toBe('/login');
  });

  it('leaves a wrong password on the sign-in call alone (no redirect, no "session expired")', async () => {
    const result = fail(firstValueFrom(http.post('/api/v1/auth/login', { email: 'a@b.test', password: 'x' })));
    backend.expectOne('/api/v1/auth/login').flush({ code: 'INVALID_CREDENTIALS' }, { status: 401, statusText: 'Unauthorized' });
    const error = await result;
    expect(error.code).toBe('INVALID_CREDENTIALS');
    expect(auth.isAuthenticated()).toBe(true);
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(router.url).toBe('/tickets?status=NEW');
  });

  it('refreshes the CSRF token once and retries a write that was rejected for it', async () => {
    const result = firstValueFrom(http.post<{ id: string }>('/api/v1/tickets', { title: 'x' }));
    backend.expectOne('/api/v1/tickets').flush({ code: 'CSRF_TOKEN_INVALID' }, { status: 403, statusText: 'Forbidden' });

    const csrf = await nextRequest(backend, '/api/v1/auth/csrf');
    expect(csrf.request.method).toBe('GET');
    csrf.flush(null);

    const retry = await nextRequest(backend, '/api/v1/tickets');
    expect(retry.request.method).toBe('POST');
    expect(retry.request.body).toEqual({ title: 'x' });
    expect(retry.request.headers.get('X-OpsDesk-Retried')).toBe('1');
    retry.flush({ id: 't-1' });

    await expect(result).resolves.toEqual({ id: 't-1' });
  });

  it('retries with the refreshed token from the cookie, not the stale one Angular attached first', async () => {
    document.cookie = 'XSRF-TOKEN=stale-token; path=/';
    try {
      const result = firstValueFrom(http.post<{ id: string }>('/api/v1/tickets', {}));
      const first = backend.expectOne('/api/v1/tickets');
      expect(first.request.headers.get('X-XSRF-TOKEN')).toBe('stale-token');
      first.flush({ code: 'CSRF_TOKEN_INVALID' }, { status: 403, statusText: 'Forbidden' });

      const csrf = await nextRequest(backend, '/api/v1/auth/csrf');
      document.cookie = 'XSRF-TOKEN=fresh-token; path='; // what the server's Set-Cookie does
      document.cookie = 'XSRF-TOKEN=fresh-token; path=/';
      csrf.flush(null);

      const retry = await nextRequest(backend, '/api/v1/tickets');
      expect(retry.request.headers.get('X-XSRF-TOKEN')).toBe('fresh-token');
      retry.flush({ id: 't-2' });
      await expect(result).resolves.toEqual({ id: 't-2' });
    } finally {
      document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
    }
  });

  it('gives up when the retry is rejected as well', async () => {
    const result = fail(firstValueFrom(http.post('/api/v1/tickets', {})));
    backend.expectOne('/api/v1/tickets').flush({ code: 'CSRF_TOKEN_INVALID' }, { status: 403, statusText: 'Forbidden' });
    (await nextRequest(backend, '/api/v1/auth/csrf')).flush(null);
    (await nextRequest(backend, '/api/v1/tickets')).flush({ code: 'CSRF_TOKEN_INVALID', message: 'Security token expired.' }, { status: 403, statusText: 'Forbidden' });
    const error = await result;
    expect(error.code).toBe('CSRF_TOKEN_INVALID');
    backend.expectNone('/api/v1/auth/csrf');
  });

  it('sends a user whose password is temporary to the change-password page', async () => {
    const result = fail(firstValueFrom(http.get('/api/v1/tickets')));
    backend.expectOne('/api/v1/tickets').flush({ code: 'PASSWORD_CHANGE_REQUIRED' }, { status: 403, statusText: 'Forbidden' });
    await result;
    expect(auth.mustChangePassword()).toBe(true);
    await vi.waitFor(() => expect(router.url).toBe('/change-password'));
  });

  it('describes a server that cannot be reached', async () => {
    const result = fail(firstValueFrom(http.get('/api/v1/tickets')));
    backend.expectOne('/api/v1/tickets').error(new ProgressEvent('error'));
    const error = await result;
    expect(error.isNetwork).toBe(true);
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('does not apply the session rules to requests that are not for the API', async () => {
    const result = fail(firstValueFrom(http.get('/assets/config.json')));
    backend.expectOne('/assets/config.json').flush(null, { status: 401, statusText: 'Unauthorized' });
    await result;
    expect(auth.isAuthenticated()).toBe(true);
    expect(router.url).toBe('/tickets?status=NEW');
  });
});
