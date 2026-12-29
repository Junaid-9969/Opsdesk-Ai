# Frontend

Angular **22** single-page application (standalone components, no NgModules), TypeScript 6 in strict mode with strict templates,
zoneless change detection, signals for state, RxJS only where streams are natural (HTTP, WebSocket). UI: Angular Material / CDK 22
(Material 3) plus a small design-token layer of our own. Source: `frontend/src/app`.

```
src/app
├── core/            application-wide singletons — nothing here knows about a specific page
│   ├── api/         typed API clients (one per backend area) and api.models.ts, the TypeScript mirror of the backend DTOs
│   ├── auth/        AuthStore (who am I, what may I do), functional guards, safe return-URL handling
│   ├── config/      AppConfigStore: the public /meta/config (field limits, password rules, workflow windows)
│   ├── http/        interceptors (CSRF, errors), ApiRequestError, mapping of server field errors onto form controls
│   ├── realtime/    WebSocket client with polling fallback, notification store
│   ├── routing/     page-title strategy
│   ├── theme/       light / dark / system theme
│   ├── ui/          toast service
│   └── util/        loaded() resource helper, queryParamSignal(), password helper
├── features/        one folder per area, each lazy-loaded: tickets, dashboard, kb, notifications, teams, sla,
│                    analytics, insights, audit, admin, auth, system
├── layout/          application shell (sidebar, top bar, account and theme menus), navigation model
└── shared/          reusable presentation: badges, tables rows, states (loading/empty/error), charts, markdown, pipes
```

## Ideas that shape the code

* **The backend is the authority.** The UI hides what a user may not do (routes use `requireAny('PERMISSION')` guards, buttons use
  the `actions` and `allowedTransitions` the API returns), but every rule is enforced again by the server. A `404`/`403` from the API is
  handled gracefully, never assumed impossible.
* **Typed from end to end.** `core/api/api.models.ts` mirrors the backend DTO records; every API method returns typed observables.
  There is no `any` in the API layer.
* **Data loading with signals.** Pages load data with `rxResource` through the small `loaded()` / `loadedOnce()` helper
  (`core/util/loaded.ts`), which gives each page `value`, `loading`, `error` and `reload()` as signals and runs the loader inside an
  injection context.
* **State lives in the URL where people expect it.** List filters, sort, page, and the dashboard period/team are query parameters
  (`features/tickets/query-state.ts`, `core/util/query-param-signal.ts`), so a filtered view can be bookmarked, shared and reloaded, and the
  browser's back button behaves.
* **Forms** are reactive and typed. Client-side validation mirrors the server limits (taken from `/meta/config`); server validation
  errors (`fieldErrors`) are placed on the matching controls (`applyServerErrors`).
* **Idempotent writes.** Creating a ticket or comment sends an `Idempotency-Key`, so a double click or a retry never duplicates.
* **Security in the client.**
  * Cookies and CSRF: `HttpClient` XSRF support reads `XSRF-TOKEN` and sends `X-XSRF-TOKEN` (names in `core/http/xsrf.ts`); on a CSRF
    rejection the interceptor refreshes the token once and retries with the new value.
  * `401` → sign-in with a `returnUrl` that is accepted only if it is an internal path.
  * No tokens or user data in `localStorage`; only the theme preference is stored (and the pre-paint script `public/theme-init.js`
    applies it before the first frame so there is no flash).
  * Text is rendered through Angular's escaping; knowledge-base Markdown goes through an own renderer that escapes everything first.
  * The production build runs under a strict Content-Security-Policy: no inline scripts, no `eval`.
* **Realtime with a safety net.** `realtime.service.ts` connects to `/api/v1/ws`, reconnects with back-off, and reloads the affected data when
  messages arrive. If no socket can be opened it polls once a minute. Pages never depend on the socket.
* **Accessibility and responsiveness.** Native semantics first (buttons are buttons, tables are tables), visible focus, labelled controls and
  live regions for errors/toasts; layouts were checked at phone, tablet and desktop widths; `prefers-reduced-motion` is respected.
* **Design tokens.** Colours, spacing and radii are CSS custom properties (`--od-*`) defined with `light-dark()`; the `data-theme`
  attribute on `<html>` selects light, dark, or follows the system. Fonts (Inter, Material Symbols) are self-hosted — no third-party requests.
* **Charts** are small hand-written SVG components (`shared/charts`): line, donut, ranked bars. They have text alternatives and use the same tokens.

## Scripts (`frontend/package.json`)

| Command | What it does |
|---|---|
| `npm start` | Dev server on http://localhost:4200, proxying `/api` and the WebSocket to http://localhost:8080 (`proxy.conf.json`) |
| `npm run build` | Production build into `dist/opsdesk-frontend/browser` (hashed file names, budgets enforced) |
| `npm test` | Unit tests once (Vitest + jsdom through `ng test`) |
| `npm run test:watch` | Unit tests in watch mode |
| `npm run e2e:install` | Downloads the Chromium used by Playwright (once per machine) |
| `npm run e2e` | End-to-end tests against a running stack (see [development.md](development.md#end-to-end-tests)) |
| `npm run e2e:typecheck` | Type-checks the e2e tests |

## Tests

* **Unit tests** (`*.spec.ts`, 125 tests): guards, the auth store, interceptors (including the CSRF retry), return-URL safety, theme service, the
  `loaded()` helper, URL-state helpers, Markdown rendering, pipes, labels, the login page behaviour, and a few project-convention checks.
* **End-to-end tests** (`e2e/*.e2e.ts`, Playwright, 18 steps): sign-in rules, role boundaries in the UI *and* the API, and the full ticket
  journey from request to confirmed closure by three different people.
