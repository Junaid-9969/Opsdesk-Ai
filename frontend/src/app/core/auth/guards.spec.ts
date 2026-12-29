import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, CanActivateFn, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { currentUser, signIn } from '../testing/test-helpers';
import { AuthStore } from './auth.store';
import { authGuard, guestGuard, requireAny } from './guards';

describe('route guards', () => {
  let router: Router;
  let auth: AuthStore;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    router = TestBed.inject(Router);
    auth = TestBed.inject(AuthStore);
    http = TestBed.inject(HttpTestingController);
  });

  const run = (guard: CanActivateFn, url = '/'): boolean | UrlTree =>
    TestBed.runInInjectionContext(() => guard({} as ActivatedRouteSnapshot, { url } as RouterStateSnapshot)) as boolean | UrlTree;
  const target = (result: boolean | UrlTree): string => (result instanceof UrlTree ? router.serializeUrl(result) : String(result));

  describe('authGuard', () => {
    it('sends guests to the sign-in page and remembers where they wanted to go', () => {
      expect(target(run(authGuard, '/tickets?status=NEW&page=2'))).toBe('/login?returnUrl=%2Ftickets%3Fstatus%3DNEW%26page%3D2');
    });

    it('does not remember the bare root', () => {
      expect(target(run(authGuard, '/'))).toBe('/login');
    });

    it('lets a signed-in user through', async () => {
      await signIn(http, auth, currentUser());
      expect(run(authGuard, '/tickets')).toBe(true);
    });

    it('holds a user with a temporary password at the change-password page', async () => {
      await signIn(http, auth, currentUser({ mustChangePassword: true }));
      expect(target(run(authGuard, '/tickets'))).toBe('/change-password');
      expect(run(authGuard, '/change-password')).toBe(true);
    });
  });

  describe('guestGuard', () => {
    it('lets guests see the sign-in page', () => {
      expect(run(guestGuard, '/login')).toBe(true);
    });

    it('sends a signed-in user to the dashboard', async () => {
      await signIn(http, auth, currentUser());
      expect(target(run(guestGuard, '/login'))).toBe('/dashboard');
    });
  });

  describe('requireAny', () => {
    it('allows a user holding one of the permissions', async () => {
      await signIn(http, auth, currentUser({ permissions: ['KB_VIEW'] }));
      expect(run(requireAny('AUDIT_VIEW', 'KB_VIEW'))).toBe(true);
    });

    it('sends everyone else to the forbidden page', async () => {
      await signIn(http, auth, currentUser({ permissions: ['KB_VIEW'] }));
      expect(target(run(requireAny('AUDIT_VIEW', 'USER_MANAGE')))).toBe('/forbidden');
    });

    it('does not let a guest through either', () => {
      expect(target(run(requireAny('KB_VIEW')))).toBe('/forbidden');
    });
  });
});
