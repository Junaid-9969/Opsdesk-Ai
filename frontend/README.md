# OpsDesk AI - frontend

Angular 22 single-page application (standalone components, signals, zoneless, strict TypeScript 6) with Angular Material 22.
It talks to the backend through relative URLs (`/api/v1/...` and the WebSocket `/api/v1/ws`), so it needs a reverse proxy
or the development proxy in front of the backend and never a backend address of its own.

Structure, state handling, theming and conventions: [../docs/frontend.md](../docs/frontend.md).
Installing the tools and running everything together: [../docs/development.md](../docs/development.md).

## Commands

Run them in this folder. Node.js 22 LTS (22.22.3 or newer) and npm 10 are required; use `npm ci` the first time.

| Command | What it does |
|---|---|
| `npm ci` | Installs exactly what `package-lock.json` says |
| `npm start` | Development server on <http://localhost:4200>; forwards `/api` and the WebSocket to <http://localhost:8080> (`proxy.conf.json`), so the backend must be running |
| `npm run build` | Production build into `dist/opsdesk-frontend/browser`; fails when a bundle-size budget is exceeded |
| `npm test` | Unit tests once (Vitest + jsdom, through `ng test`); `npm run test:watch` re-runs on every save |
| `npm run e2e:install` | Downloads the Chromium that Playwright drives (once per machine) |
| `npm run e2e` | Playwright end-to-end tests in `e2e/` against a **running stack** with the demo accounts |
| `npm run e2e:typecheck` | Type-checks the end-to-end tests |

End-to-end tests read two environment variables: `E2E_SEED_PASSWORD` (the password the stack was started with as
`OPSDESK_SEED_PASSWORD`) and `E2E_BASE_URL` (default `http://localhost:4200`; use `http://localhost:8080` for the Docker stack).
PowerShell:

```powershell
$env:E2E_SEED_PASSWORD = "<your OPSDESK_SEED_PASSWORD>"
$env:E2E_BASE_URL = "http://localhost:8080"
npm run e2e
```

## Where things are

```
src/app/core      API clients, auth store and guards, HTTP interceptors, realtime, theme, config
src/app/features  one lazy-loaded folder per area: tickets, dashboard, kb, notifications, teams, sla, analytics, insights, audit, admin, auth, system
src/app/layout    application shell (sidebar, top bar, menus)
src/app/shared    badges, state components, charts, markdown, pipes
src/styles.scss   design tokens (--od-*), light and dark theme, Material overrides
e2e/              Playwright tests
public/           favicon and theme-init.js (sets the theme before the first paint)
```

Production serving (nginx, strict Content-Security-Policy, caching rules) lives in `../infrastructure/nginx`.
