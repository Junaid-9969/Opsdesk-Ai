import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { ApiRequestError } from '../../core/http/api-request-error';
import { TestPage, currentUser, nextRequest } from '../../core/testing/test-helpers';
import { LoginComponent, loginErrorMessage } from './login';

describe('loginErrorMessage', () => {
  it('keeps the network message', () => {
    expect(loginErrorMessage(new ApiRequestError(0, 'NETWORK', 'The server cannot be reached.'))).toBe('The server cannot be reached.');
  });

  it('tells the user how long to wait after too many attempts', () => {
    const tooMany = (seconds: number | null) => loginErrorMessage(new ApiRequestError(429, 'RATE_LIMITED', 'x', [], null, seconds));
    expect(tooMany(45)).toBe('Too many sign-in attempts. Try again in about 45 seconds.');
    expect(tooMany(89)).toBe('Too many sign-in attempts. Try again in about 89 seconds.');
    expect(tooMany(90)).toBe('Too many sign-in attempts. Try again in about 2 minutes.');
    expect(tooMany(601)).toBe('Too many sign-in attempts. Try again in about 11 minutes.');
    expect(tooMany(null)).toBe('Too many sign-in attempts. Wait a few minutes and try again.');
  });

  it('never says whether the e-mail or the password was wrong', () => {
    const expected = 'The e-mail address or password is not correct.';
    expect(loginErrorMessage(new ApiRequestError(401, 'INVALID_CREDENTIALS', 'Bad credentials'))).toBe(expected);
    expect(loginErrorMessage(new ApiRequestError(400, 'INVALID_CREDENTIALS', 'Bad credentials'))).toBe(expected);
  });

  it('reports server problems and other failures sensibly', () => {
    expect(loginErrorMessage(new ApiRequestError(503, 'UNAVAILABLE', 'x'))).toBe('The service has a problem right now. Try again in a moment.');
    expect(loginErrorMessage(new ApiRequestError(423, 'ACCOUNT_LOCKED', 'This account is locked.'))).toBe('This account is locked.');
    expect(loginErrorMessage(new ApiRequestError(400, 'X', ''))).toBe('Sign-in failed. Try again.');
  });
});

describe('LoginComponent', () => {
  let fixture: ComponentFixture<LoginComponent>;
  let backend: HttpTestingController;
  let router: Router;
  const root = (): HTMLElement => fixture.nativeElement as HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideRouter([
          { path: 'dashboard', component: TestPage },
          { path: 'tickets', component: TestPage },
          { path: 'login', component: LoginComponent },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    fixture = TestBed.createComponent(LoginComponent);
    backend = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    fixture.detectChanges();
    await fixture.whenStable();
  });

  afterEach(() => backend.verify());

  const type = (selector: string, value: string): void => {
    const input = root().querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  };
  const submit = (): void => root().querySelector<HTMLButtonElement>('button[type=submit]')!.click();
  const alertText = (): string | null => root().querySelector('[role=alert]')?.textContent?.trim() ?? null;

  it('asks for both fields and does not call the server while the form is incomplete', async () => {
    submit();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    backend.expectNone('/api/v1/auth/csrf');
    expect(root().textContent).toContain('Enter your e-mail address.');
  });

  it('rejects an address that is not an e-mail address', async () => {
    type('input[type=email]', 'not-an-email');
    type('input[autocomplete=current-password]', 'pw');
    submit();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    backend.expectNone('/api/v1/auth/csrf');
    expect(root().textContent).toContain('Enter a valid e-mail address.');
  });

  it('shows a notice after the session ended', async () => {
    fixture.componentRef.setInput('expired', '1');
    fixture.detectChanges();
    expect(root().querySelector('[role=status]')?.textContent).toContain('Your session ended');
  });

  it('signs in and opens the dashboard', async () => {
    type('input[type=email]', '  agent@demo.example ');
    type('input[autocomplete=current-password]', 'pw-123456');
    submit();

    (await nextRequest(backend, '/api/v1/auth/csrf')).flush(null);
    const login = await nextRequest(backend, '/api/v1/auth/login');
    expect(login.request.body).toEqual({ email: 'agent@demo.example', password: 'pw-123456' });
    login.flush(currentUser());

    await vi.waitFor(() => expect(router.url).toBe('/dashboard'));
  });

  it('goes back to the page the user came from', async () => {
    fixture.componentRef.setInput('returnUrl', '/tickets?status=NEW');
    type('input[type=email]', 'agent@demo.example');
    type('input[autocomplete=current-password]', 'pw-123456');
    submit();
    (await nextRequest(backend, '/api/v1/auth/csrf')).flush(null);
    (await nextRequest(backend, '/api/v1/auth/login')).flush(currentUser());
    await vi.waitFor(() => expect(router.url).toBe('/tickets?status=NEW'));
  });

  it('ignores a return address that points to another site', async () => {
    fixture.componentRef.setInput('returnUrl', 'https://evil.test/phish');
    type('input[type=email]', 'agent@demo.example');
    type('input[autocomplete=current-password]', 'pw-123456');
    submit();
    (await nextRequest(backend, '/api/v1/auth/csrf')).flush(null);
    (await nextRequest(backend, '/api/v1/auth/login')).flush(currentUser());
    await vi.waitFor(() => expect(router.url).toBe('/dashboard'));
  });

  it('shows one neutral message for a wrong password and clears the password field', async () => {
    type('input[type=email]', 'agent@demo.example');
    type('input[autocomplete=current-password]', 'wrong-password');
    submit();
    (await nextRequest(backend, '/api/v1/auth/csrf')).flush(null);
    (await nextRequest(backend, '/api/v1/auth/login')).flush({ code: 'INVALID_CREDENTIALS', message: 'Bad credentials' }, { status: 401, statusText: 'Unauthorized' });

    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(alertText()).toBe('The e-mail address or password is not correct.');
    });
    expect(root().querySelector<HTMLInputElement>('input[autocomplete=current-password]')!.value).toBe('');
    expect(root().querySelector<HTMLInputElement>('input[type=email]')!.value).toBe('agent@demo.example');
    expect(router.url).not.toBe('/dashboard');
  });

  it('can show and hide the password', () => {
    const field = (): HTMLInputElement => root().querySelector<HTMLInputElement>('input[autocomplete=current-password]')!;
    const toggle = root().querySelector<HTMLButtonElement>('button[aria-pressed]')!;
    expect(field().type).toBe('password');
    toggle.click();
    fixture.detectChanges();
    expect(field().type).toBe('text');
    expect(toggle.getAttribute('aria-label')).toBe('Hide password');
    toggle.click();
    fixture.detectChanges();
    expect(field().type).toBe('password');
  });
});
