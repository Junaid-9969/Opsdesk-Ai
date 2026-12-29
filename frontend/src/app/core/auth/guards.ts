import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Permission } from '../api/api.models';
import { AuthStore } from './auth.store';

/** Requires a signed-in user; a temporary password must be changed before anything else is reachable. */
export const authGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthStore);
  const router = inject(Router);
  if (!auth.isAuthenticated()) {
    return router.createUrlTree(['/login'], { queryParams: state.url === '/' ? {} : { returnUrl: state.url } });
  }
  if (auth.mustChangePassword() && !state.url.startsWith('/change-password')) {
    return router.createUrlTree(['/change-password']);
  }
  return true;
};

/** The sign-in page is for guests only. */
export const guestGuard: CanActivateFn = () => {
  const auth = inject(AuthStore);
  return auth.isAuthenticated() ? inject(Router).createUrlTree(['/dashboard']) : true;
};

/** Allows the route when the user holds at least one of the permissions. UI convenience: the server decides. */
export function requireAny(...permissions: Permission[]): CanActivateFn {
  return () => (inject(AuthStore).hasAny(...permissions) ? true : inject(Router).createUrlTree(['/forbidden']));
}
