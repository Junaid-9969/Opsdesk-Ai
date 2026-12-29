import { HttpClient, HttpErrorResponse, HttpInterceptorFn, HttpXsrfTokenExtractor } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, switchMap, throwError } from 'rxjs';
import { AuthStore } from '../auth/auth.store';
import { API_BASE } from '../api/http';
import { ApiRequestError, toApiRequestError } from './api-request-error';
import { XSRF_HEADER_NAME } from './xsrf';

const PUBLIC_PATHS = [`${API_BASE}/auth/login`, `${API_BASE}/auth/me`, `${API_BASE}/auth/csrf`];

/**
 * Turns every failure into an ApiRequestError and applies the session rules in one place:
 * 401 on a protected call sends the user to the sign-in page, a temporary password forces the change-password page,
 * and a stale CSRF token is refreshed once and the request retried.
 */
export const apiErrorInterceptor: HttpInterceptorFn = (request, next) => {
  const auth = inject(AuthStore);
  const router = inject(Router);
  const http = inject(HttpClient);
  const xsrf = inject(HttpXsrfTokenExtractor);
  const isApi = request.url.startsWith(API_BASE);

  return next(request).pipe(
    catchError((raw: unknown) => {
      if (!isApi || !(raw instanceof HttpErrorResponse)) {
        return throwError(() => toApiRequestError(raw));
      }
      const error = toApiRequestError(raw);

      if (error.code === 'CSRF_TOKEN_INVALID' && !request.headers.has('X-OpsDesk-Retried')) {
        return http.get(`${API_BASE}/auth/csrf`).pipe(
          // Angular's own XSRF interceptor runs before this one and already put the stale token on the request, so the
          // retry must carry the token from the cookie the server just set.
          switchMap(() => {
            const token = xsrf.getToken();
            return next(request.clone({ setHeaders: { 'X-OpsDesk-Retried': '1', ...(token ? { [XSRF_HEADER_NAME]: token } : {}) } }));
          }),
          catchError((retryError: unknown) => throwError(() => toApiRequestError(retryError))),
        );
      }
      if (error.status === 401 && !PUBLIC_PATHS.some((p) => request.url.startsWith(p))) {
        auth.clear();
        if (!router.url.startsWith('/login')) {
          void router.navigate(['/login'], { queryParams: { returnUrl: router.url, expired: '1' } });
        }
      }
      if (error.code === 'PASSWORD_CHANGE_REQUIRED') {
        auth.markMustChangePassword();
        if (!router.url.startsWith('/change-password')) {
          void router.navigate(['/change-password']);
        }
      }
      return throwError(() => error as ApiRequestError);
    }),
  );
};
