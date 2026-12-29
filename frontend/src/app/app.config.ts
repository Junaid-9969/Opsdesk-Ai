import { ApplicationConfig, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideHttpClient, withInterceptors, withXsrfConfiguration } from '@angular/common/http';
import { TitleStrategy, provideRouter, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { routes } from './app.routes';
import { AuthStore } from './core/auth/auth.store';
import { apiErrorInterceptor } from './core/http/interceptors';
import { XSRF_COOKIE_NAME, XSRF_HEADER_NAME } from './core/http/xsrf';
import { PageTitleStrategy } from './core/routing/page-title.strategy';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding(), withInMemoryScrolling({ scrollPositionRestoration: 'enabled' })),
    // The session is an HttpOnly cookie. Angular's XSRF support copies the XSRF-TOKEN cookie into X-XSRF-TOKEN on
    // every state-changing request to the same origin, which is exactly what the backend's CSRF check expects.
    provideHttpClient(withInterceptors([apiErrorInterceptor]), withXsrfConfiguration({ cookieName: XSRF_COOKIE_NAME, headerName: XSRF_HEADER_NAME })),
    { provide: TitleStrategy, useClass: PageTitleStrategy },
    // Find out whether a session already exists before the first route is evaluated, so reloads keep you signed in.
    provideAppInitializer(() => inject(AuthStore).restore()),
  ],
};
