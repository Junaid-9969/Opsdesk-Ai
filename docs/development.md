# Development guide

How to install the tools, run OpsDesk AI on your own computer, change it and test it. Written for **Windows 10/11, PowerShell
and VS Code**; Linux and macOS differ only in the install commands and in `./mvnw` instead of `.\mvnw.cmd`.

> Deploying is a separate topic: see [deployment.md](deployment.md). What is finished and what is not: [status.md](status.md).

## 1. Tools and versions

| Tool | Version | Needed for | Install (Windows, in PowerShell) |
|---|---|---|---|
| **JDK** (Temurin) | **21** (newer also works, 21 is what the project targets) | backend | `winget install --id EclipseAdoptium.Temurin.21.JDK -e` |
| **Node.js** | **22 LTS** (22.22.3 or newer; Angular 22 also accepts 24.15+ and 26+) | frontend | `winget install --id OpenJS.NodeJS.22 -e` |
| **Docker Desktop** | current | the database container, the full-stack run, backend integration tests | `winget install --id Docker.DockerDesktop -e` |
| PostgreSQL | **16** | the database, *only if you do not use Docker* | `winget install --id PostgreSQL.PostgreSQL.16 -e` |
| **Git** | current | version control, GitHub | `winget install --id Git.Git -e` |
| **VS Code** | current | editor (recommended) | `winget install --id Microsoft.VisualStudioCode -e` |
| Maven | **not needed** | - | the wrapper (`backend\mvnw.cmd`) downloads Maven 3.9.11 on the first run |
| npm | comes with Node.js (10.x) | frontend | - |

After installing anything, **close PowerShell and open a new window** so that the new `PATH` is picked up. Docker Desktop
needs a restart of Windows the first time (it installs WSL 2) and must be *running* (whale icon, "Engine running") whenever
you use Docker.

Check everything in one go (read-only, changes nothing):

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\check-prerequisites.ps1
```

It prints `[OK]`, `[WARN]` or `[FAIL]` for the tools, the ports and your `.env`, each with the command that fixes it. Or check by hand:

```powershell
java -version        # openjdk version "21.0.x"  (and: javac -version)
node --version       # v22.x.y
npm --version        # 10.x.y
docker --version
git --version
```

> **PowerShell says "running scripts is disabled on this system" when you type `npm`?** That is the default Windows policy. Fix
> it once, for your user only: `Set-ExecutionPolicy -Scope CurrentUser -ExecutionPolicy RemoteSigned`.

Put the project in a short path **outside OneDrive**, for example `C:\dev\OpsDesk-AI`. `node_modules` and `target\` hold tens of
thousands of files; OneDrive syncing them is slow, and deep paths run into the Windows 260-character limit.

## 2. Quick start (about 15 minutes after the installs)

```powershell
cd C:\dev\OpsDesk-AI

# 1. configuration: copy the template, then fill in the two blank passwords
Copy-Item .env.example .env
notepad .env
#    OPSDESK_DB_PASSWORD   = any password for your LOCAL database (letters and digits are safest)
#    OPSDESK_SEED_PASSWORD = the password of ALL demo accounts: 10+ characters, a letter and a digit,
#                            and not containing the word "admin"

# 2. database (Docker Desktop must be running)
docker compose up -d db

# 3. backend, in this window (first run downloads Maven and all libraries: a few minutes)
cd backend
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

Open a **second** PowerShell window:

```powershell
# 4. frontend
cd C:\dev\OpsDesk-AI\frontend
npm ci
npm start
```

Open **http://localhost:4200** and sign in as `admin@demo.example` with your `OPSDESK_SEED_PASSWORD`.

Windows may show a firewall prompt for Java or Node: "Cancel" or "Allow on private networks" are both fine, everything runs on
`localhost`.

What happens in the background:

* The backend starts on **http://localhost:8080**, connects to PostgreSQL, applies the Flyway migrations (`V1` schema,
  `V2` reference data), starts the background jobs and - because of the `dev` profile and your `OPSDESK_SEED_PASSWORD` - creates
  the demo data once. The log says `Demo data created: 9 accounts, ... Sign in with one of [...]`.
* `npm start` serves the Angular app on **http://localhost:4200** and forwards `/api` and the WebSocket to port 8080
  (`frontend/proxy.conf.json`). The browser therefore only talks to one origin: no CORS, first-party cookies.
* Use exactly `http://localhost:4200` (not `127.0.0.1`): the allowed WebSocket/CORS origin defaults to that address.

Check the backend directly:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health      # status : UP
Start-Process http://localhost:8080/swagger-ui.html           # API documentation (dev profile only)
```

Stop with `Ctrl+C` in each window; `docker compose stop db` stops the database, data is kept.

### Why `$env:SPRING_PROFILES_ACTIVE = "dev"`?

The `.env` file feeds the `${OPSDESK_...}` settings of the backend, but Spring Boot decides *which profile is active* before it
reads that file, so the profile cannot be set there. Without the `dev` profile the backend runs with the hardened defaults:
`Secure` cookies (the browser then drops them on plain `http`, so sign-in appears to work and the next request is `401`), no
Swagger and no demo data. Alternatives to the environment variable:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"      # the quotes are required in PowerShell
```

The variable only lives in that window. Set it again in every new backend window (or add it to your PowerShell profile).

## 3. The database

### Option A - Docker (recommended)

`docker compose up -d db` starts PostgreSQL 16 using the name, user and password from `.env`, published only on
`127.0.0.1:5432`. The data lives in the Docker volume `opsdesk_opsdesk-db`.

```powershell
docker compose ps                  # the db service should say "healthy"
docker compose logs db             # PostgreSQL's own log
docker compose stop db             # stop, keep the data
docker compose down -v             # DELETE the data (volume) - this resets everything, including the demo data
```

The volume keeps the **password it was created with**. If you change `OPSDESK_DB_PASSWORD` later, either run
`docker compose down -v` (loses data) or change the password inside the database:
`docker compose exec db psql -U opsdesk -d opsdesk -c "ALTER ROLE opsdesk PASSWORD 'new-password'"`.

Port 5432 already taken (a PostgreSQL of your own)? Set `OPSDESK_DB_PORT=5433` **and** change the port in
`OPSDESK_DB_URL` (`jdbc:postgresql://localhost:5433/opsdesk`) in `.env`.

### Option B - PostgreSQL 16 installed on Windows

Install it (`winget install --id PostgreSQL.PostgreSQL.16 -e`; the installer asks for a password for the `postgres`
superuser and a port, keep 5432). Then create the role and the database - the names and password must match `.env`:

```powershell
& "C:\Program Files\PostgreSQL\16\bin\psql.exe" -U postgres -h localhost
```

```sql
CREATE ROLE opsdesk LOGIN PASSWORD 'the-password-from-your-.env';
CREATE DATABASE opsdesk OWNER opsdesk ENCODING 'UTF8';
\q
```

No extension and no superuser rights are needed: the schema is plain SQL. You do not create tables - **Flyway** does that when
the backend starts (`backend/src/main/resources/db/migration`). To look inside, use `psql`, DBeaver, pgAdmin or the VS Code
"PostgreSQL" extension with host `localhost`, port `5432`, database `opsdesk`.

### Resetting development data

```powershell
docker compose down -v ; docker compose up -d db      # empty database
```

Start the backend again: Flyway recreates the schema and, with `OPSDESK_SEED_PASSWORD` set, the demo data.

## 4. Demo accounts

Created only by the `dev` profile, only on an empty system, all with the password from `OPSDESK_SEED_PASSWORD`. They are not
created by the `prod` profile, which refuses to seed. (`OPSDESK_SEED_ENABLED=false` keeps even the `dev` profile from creating them.)

| E-mail | Role | Team | Good for trying |
|---|---|---|---|
| `admin@demo.example` | Admin | - | users, teams, categories, SLA policies, settings, notification rules, AI configuration, system status, organisation-wide analytics, reading the audit log |
| `lead@demo.example` | Team lead | Service Desk, Business Applications | the team queue, assigning to colleagues, publishing knowledge-base articles, team analytics, recurring problems |
| `netlead@demo.example` | Team lead | Network Operations | the same for another team: check that Lena's tickets are not visible |
| `agent@demo.example` | Agent | Service Desk | accepting, working and resolving tickets, internal notes, writing knowledge-base drafts |
| `agent2@demo.example` | Agent | Service Desk, Business Applications | a colleague in the same queue |
| `netagent@demo.example` | Agent | Network Operations | an agent of another team |
| `emma@demo.example` | Employee | - | reporting a problem, answering questions, confirming a resolution |
| `eli@demo.example` | Employee | - | a second requester: Emma must not see Eli's tickets (she gets 404) |
| `auditor@demo.example` | Auditor | - | the audit log with CSV export; no access to ticket content |

A good first tour: sign in as **Emma** (create a ticket), then as **Ann Agent** in another browser profile or a private window
(accept it, work on it, add an internal note, resolve it), back as Emma (read the reply, confirm), and finally as **Rita** and the
**auditor** (the audit log shows every step). Two sessions at the same time need two browser profiles or one private window,
because the session cookie is per browser.

The permission matrix is in [permission-matrix.md](permission-matrix.md).

## 5. Running the whole stack in Docker

This is the production-like run: PostgreSQL, the backend image and an nginx image with the compiled Angular app, exactly as they
would be deployed.

```powershell
# .env: OPSDESK_PROFILE=dev (the template's default), OPSDESK_DB_PASSWORD and OPSDESK_SEED_PASSWORD filled in
docker compose up -d --build
docker compose ps                  # wait until db, backend and frontend are all "healthy" (first build: 5-10 minutes)
Start-Process http://localhost:8080
```

`docker compose logs -f backend` follows the backend; `docker compose down` stops everything (`-v` also deletes the data).
Run the backend **either** with Maven (section 2) **or** in Docker, not both: they would fight for port 8080. The compose
database on 5432 can stay up for both.

With `OPSDESK_PROFILE=prod` (the compose default when the variable is missing) the cookies are `Secure` and **need HTTPS**:
Chrome and Edge accept them on `http://localhost`, other browsers may not. For anything but a quick look use `dev` locally and read
[deployment.md](deployment.md) for production.

## 6. Tests

### Backend

```powershell
cd backend
.\mvnw.cmd test                              # unit tests (*Test): fast, no database, no Docker
.\mvnw.cmd verify                            # unit + integration tests (*IT): needs Docker running
.\mvnw.cmd test "-Dtest=RoleTest"            # one test class (the quotes are required in PowerShell)
```

The integration tests start a **throw-away PostgreSQL 16 container** with Testcontainers, run the real Flyway migrations
against it and drive the real HTTP API with the real security configuration. They never touch your development database.
Reports: `backend\target\surefire-reports` and `backend\target\failsafe-reports`.

### Frontend

```powershell
cd frontend
npm test                                     # unit tests (Vitest, 125 tests); npm run test:watch re-runs on every save
npm run build                                # production build; fails when a size budget is exceeded
npm run e2e:typecheck                        # type-checks the Playwright tests
```

### End-to-end tests

`frontend\e2e` holds Playwright tests that drive a real Chromium through the real UI against a **running stack**: they sign in
with the demo accounts, create and work a ticket through its whole life, and check what each role may and may not see.

```powershell
# the stack: either "docker compose up -d --build" (web UI on :8080) or backend + "npm start" (web UI on :4200)
cd frontend
npm run e2e:install                          # once: downloads the Chromium that Playwright drives
$env:E2E_SEED_PASSWORD = "<your OPSDESK_SEED_PASSWORD>"
$env:E2E_BASE_URL = "http://localhost:8080"   # default is http://localhost:4200
npm run e2e
```

They need the demo data (the `dev` profile plus `OPSDESK_SEED_PASSWORD`), create tickets with unique titles and do not clean up,
so run them against a development stack. A failing test leaves a screenshot and a trace in `frontend\test-results` (replay a trace
with `npx playwright show-trace <path to trace.zip>`). GitHub Actions runs the same suite against the Docker stack on every push
([`.github/workflows/ci.yml`](../.github/workflows/ci.yml)).

## 7. Everyday commands

| Task | Command (from the folder shown) |
|---|---|
| Start database | `docker compose up -d db` (root) |
| Start backend | `$env:SPRING_PROFILES_ACTIVE="dev"; .\mvnw.cmd spring-boot:run` (`backend`) |
| Start frontend | `npm start` (`frontend`) |
| Build the backend jar | `.\mvnw.cmd -DskipTests package` -> `backend\target\opsdesk-backend-1.0.0.jar` |
| Build the frontend | `npm run build` -> `frontend\dist\opsdesk-frontend\browser` |
| Reset development data | `docker compose down -v; docker compose up -d db` (root) |
| New Angular component | `npx ng generate component features/tickets/my-thing` (`frontend`) |
| Update dependencies | `npm outdated` / `npm update`; Dependabot proposes updates on GitHub |

## 8. Working on the code

* Layout and the reasons for it: [architecture.md](architecture.md) (backend modules, packages), [frontend.md](frontend.md)
  (Angular structure, state, theming), [database.md](database.md) (schema), [api-overview.md](api-overview.md) (endpoints).
* **Schema changes are new migrations**: add `V3__what_changed.sql` next to the existing ones and never edit `V1`/`V2` once
  they have run anywhere that matters. Hibernate only *validates* the schema, so entity and schema must agree.
* **Every new endpoint needs** a `@PreAuthorize`, a resource-level check in the service (use `TicketVisibility` for tickets), and
  a test that the wrong role is refused. The role -> permission table is pinned by `RoleTest`; update
  [permission-matrix.md](permission-matrix.md) together with it.
* **Every state change of a ticket** goes through `TicketWorkflow` and writes an event; do not update `tickets.status` directly.
* Frontend: strict TypeScript (avoid `any`), strictly type-checked templates, feature routes that are lazy and guarded by a permission. Colours, spacing and
  radii come from the `--od-*` tokens in `src/styles.scss`, never hard-coded, so light and dark theme keep working.
* Configuration is read from the environment: add new settings to `OpsDeskProperties`, give them a safe default, list them in
  `.env.example` and in the table of [deployment.md](deployment.md). **Never** put a real secret in a file in the repository.
* VS Code recommends its extensions when you open the folder (`.vscode/extensions.json`): Java and Spring Boot packs, Angular
  language service, Playwright, Prettier, Docker, PowerShell.

Git, once:

```powershell
git init
git add .
git status                  # .env, node_modules, target and dist must NOT be listed
git commit -m "Initial import of OpsDesk AI"
```

`.gitignore` already excludes `.env`, `node_modules`, `target`, `dist`, `.angular`, test output and IDE folders. On Linux and
macOS (or in a pipeline), the Maven wrapper script needs its executable bit; after the first `git add` on Windows run
`git update-index --chmod=+x backend/mvnw` (CI avoids the problem with `sh ./mvnw`).

## 9. Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `mvnw.cmd` says it cannot find Java / `release version 21 not supported` | A JDK older than 21 (or none) is first on `PATH`/`JAVA_HOME`. `java -version` must say 21+. Open a new window after installing. |
| First `mvnw.cmd` run seems stuck | It is downloading Maven and all the libraries; give it a few minutes. Behind a company proxy set `HTTPS_PROXY` or Maven proxy settings. |
| `Connection to localhost:5432 refused` | The database is not running: `docker compose up -d db`, then `docker compose ps` must say `healthy`. Docker Desktop must be running. |
| `FATAL: password authentication failed for user "opsdesk"` | `OPSDESK_DB_PASSWORD` in `.env` differs from the password the database was created with; see "The volume keeps the password" in section 3. |
| `Flyway ... Validate failed` / `Schema-validation: missing column` | The database was created by another version of the schema. In development: `docker compose down -v` and start again. Never edit an applied migration. |
| Sign-in "works", but the next screen says you are signed out | The backend runs without the `dev` profile, so its cookie is `Secure` and plain `http` drops it. Set `$env:SPRING_PROFILES_ACTIVE = "dev"` in the backend window and restart it. |
| No demo accounts | `OPSDESK_SEED_PASSWORD` empty or against the password rules (10+ characters, a letter, a digit, no "admin"), profile not `dev`, or the user table was not empty. The backend log says which (`Demo data not created: ...`). Reset with `docker compose down -v`. |
| `Port 8080 was already in use` | Another program (or the Docker stack) uses it. `Get-NetTCPConnection -LocalPort 8080 \| Select-Object OwningProcess`, then `Get-Process -Id <that id>`. Or run the backend on `$env:PORT = "8081"` and change the target in `frontend\proxy.conf.json`. |
| `npm start`: `ECONNREFUSED 127.0.0.1:8080` in the log | The backend is not up yet (or crashed). Wait for `Started OpsDeskApplication`, then reload. |
| Live updates / notification badge never refresh | The WebSocket was refused: open the app as `http://localhost:4200`, not `127.0.0.1`, and check `OPSDESK_CORS_ALLOWED_ORIGINS` if you changed it. |
| `npm ci` warns `EBADENGINE` | Node.js is older than 22.22.3. `winget install --id OpenJS.NodeJS.22 -e` and reopen the window. |
| `npm.ps1 cannot be loaded because running scripts is disabled` | `Set-ExecutionPolicy -Scope CurrentUser -ExecutionPolicy RemoteSigned` |
| Playwright: `Executable doesn't exist` | `npm run e2e:install` (once per machine). |
| e2e: `Set E2E_SEED_PASSWORD ...` | Export the same password the stack was started with (section 6). |
| `error during connect ... dockerDesktopLinuxEngine` | Docker Desktop is not running; start it and wait for "Engine running". |
| Docker build fails while downloading dependencies | Network or proxy issue; retry `docker compose build --no-cache backend`. |
| `Operation not permitted` / very slow builds in `node_modules` or `target` | OneDrive or an antivirus is scanning the folder. Move the project to `C:\dev` and exclude it from scanning. |

Still stuck? Read the first `ERROR` line of the backend log (it names the setting or the table at fault) or run
`docker compose logs backend`; the API's error responses carry a `correlationId` that also appears in the log line.
