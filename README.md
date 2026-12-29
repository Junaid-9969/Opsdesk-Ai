# OpsDesk AI

An IT service-desk (ITSM) platform: employees report incidents and request services, agents work them against SLA clocks,
team leads watch their teams, administrators run the system and auditors read the audit trail. Angular single-page app,
Spring Boot REST/WebSocket backend, PostgreSQL.

> **Status: first-stage release.** The service-desk core is complete. The generative AI features (triage, summaries, reply
> drafts, natural-language search) and file attachments are **not built yet**; the app says so wherever they would appear.
> The backend has been compiled and unit-tested but **has not been started with Maven in the environment it was written in**;
> read [docs/status.md](docs/status.md) for exactly what was and was not verified before you rely on it.

## Problem statement

Support requests arrive through chat, e-mail and hallway conversations: nobody can say what is open, who owns it, whether a
promise to the requester is about to be broken, or what was decided last time the same thing broke. OpsDesk AI keeps one
ticket per problem, one owner, a visible clock, an unalterable history and a shared knowledge base.

## Main features

* **Tickets**: incidents and service requests, impact x urgency priority, a strict workflow (`NEW` -> `TRIAGED` -> `IN_PROGRESS`
  -> `WAITING_FOR_USER` -> `RESOLVED` -> `CLOSED`, plus `REOPENED`), public replies and internal notes, tags, linked tickets,
  full-text search, filters.
* **SLA engine**: business calendars and holidays, first-response and resolution clocks, pause while waiting for the requester,
  `AT_RISK` and `BREACHED` detection every minute.
* **Roles and permissions** enforced by the backend on every endpoint; a ticket you may not see answers `404`.
* **Audit**: append-only ticket history and audit trail (database triggers), searchable, CSV export.
* **Notifications**: in-app with live updates over WebSocket, per-event rules, optional SMTP e-mail.
* **Knowledge base**: draft / published / archived articles, revisions, staff-only visibility, feedback, full-text search.
* **Dashboards and analytics** per role, computed from real queries ([docs/metrics.md](docs/metrics.md)).
* **Administration**: users, teams, categories, SLA policies, settings, notification rules, system status.
* **Interface**: responsive layouts, light / dark / system theme, self-hosted fonts.
* **Security**: HttpOnly cookie sessions stored in PostgreSQL, CSRF protection, exact-origin CORS, sign-in throttling, password
  policy, strict CSP and security headers, no secrets in the repository ([docs/security.md](docs/security.md)).

## User roles

| Role | Can |
|---|---|
| **Employee** | Report problems, follow and answer their own tickets, confirm or reject a resolution, read knowledge-base articles |
| **Agent** | Work tickets of their teams: accept, update, internal notes, resolve; write knowledge-base drafts |
| **Team lead** | Everything an agent can, plus assign within the teams they lead, publish articles, team analytics and recurring problems |
| **Admin** | Everything: users, teams, categories, SLA, settings, system status, organisation-wide analytics |
| **Auditor** | Read the audit log and export it; no access to ticket content |

The full table of 31 permissions is in [docs/permission-matrix.md](docs/permission-matrix.md).

## Key workflows

1. An employee reports a problem (title, category, impact, urgency, description); the system numbers it `OPS-001xxx`, sets the
   priority, starts the SLA clocks and notifies the team.
2. An agent accepts it, works on it, talks to the requester in public replies and to colleagues in internal notes; asking the
   requester a question pauses the resolution clock.
3. The agent resolves it with a resolution summary; the requester confirms (closed) or reopens it within the reopen window
   (default 7 days). Unanswered resolved tickets close automatically after 5 days.
4. Every step is recorded in the ticket history and the audit trail; team leads and administrators see queues, breaches and trends.

Lifecycle diagram and rules: [docs/ticket-lifecycle.md](docs/ticket-lifecycle.md).

## Technology stack

| Layer | Technology | Version |
|---|---|---|
| Language / runtime (backend) | Java (Temurin recommended) | **21** |
| Backend framework | Spring Boot (Spring Framework 7, Spring Security 7.1, Spring Data JPA with Hibernate ORM 7, Spring Session JDBC, Spring WebSocket) | **4.1.2** |
| Database | PostgreSQL | **16** |
| Migrations | Flyway (through Spring Boot) | managed by Spring Boot 4.1.2 |
| API docs | springdoc-openapi | 3.1.1 |
| Build (backend) | Maven via the wrapper | 3.9.11 |
| Backend tests | JUnit 6, Testcontainers (PostgreSQL), MockMvc | managed by Spring Boot 4.1.2 |
| Frontend framework | Angular (standalone components, signals, zoneless) | **22.2** (core 22.2.3, CLI 22.2.5) |
| UI components | Angular Material and CDK (Material 3) | 22.2.7 |
| Language (frontend) | TypeScript, strict mode | 6.0.3 |
| Frontend tests | Vitest + jsdom, Playwright (Chromium) | 5.0.5 + 30.1.3, 1.63.0 |
| Runtime tools | Node.js, npm | **22 LTS** (built with 22.23.4), 10.9.9 |
| Containers | Docker Compose; `postgres:16-alpine`, `eclipse-temurin:21-jre-alpine`, `nginxinc/nginx-unprivileged:stable-alpine` | - |
| CI | GitHub Actions | - |

`docker compose` and Playwright are optional for everyday work; see Prerequisites.

## Architecture overview

```mermaid
flowchart LR
    Browser["Browser<br/>Angular SPA"] -->|"HTTPS"| Web["nginx<br/>static files + /api proxy"]
    Web --> API["Spring Boot<br/>modular monolith"]
    API --> DB[("PostgreSQL 16")]
    API -.->|"optional"| SMTP["SMTP"]
    API -.->|"not connected in this release"| AI["AI provider"]
```

* One deployable backend (a **modular monolith**): packages per business area, communicating through services and domain events.
* One public origin: the browser talks only to nginx (or to `ng serve` in development), which forwards `/api` and the WebSocket. Cookies are
  first-party, so there is no cross-site configuration.
* PostgreSQL holds everything stateful: data, sessions, job state. Flyway owns the schema; Hibernate only validates it.
* JPA for the few aggregates that benefit from it, plain SQL (`JdbcClient`) for lists, search and dashboards.

More: [docs/architecture.md](docs/architecture.md).

## Repository structure

```
OpsDesk-AI/
├── backend/            Spring Boot application (Maven)
│   ├── src/main/java/com/opsdesk/     one package per module (below)
│   ├── src/main/resources/            application*.yml, db/migration (Flyway V1, V2)
│   └── src/test/java/                 unit tests (*Test) and integration tests (*IT)
├── frontend/           Angular application, unit tests, Playwright end-to-end tests (e2e/)
├── infrastructure/     Dockerfiles and the nginx configuration
├── docs/               architecture, database, security, lifecycle, SLA, AI, API, deployment ...
├── scripts/            check-prerequisites.ps1 (read-only environment check for Windows)
├── .github/            CI workflow and Dependabot
├── docker-compose.yml  database + backend + web server
├── .env.example        every setting, placeholders only
└── README.md
```

### Backend modules (`com.opsdesk.*`)

`tickets` (aggregate, workflow, visibility, search), `sla`, `kb`, `notifications`, `analytics`, `ai`, `admin` (users, teams,
categories, settings, audit, system status, bootstrap, dev seeder), `auth` and `security`, `audit`, `idempotency`, `jobs`,
`common`, `config`, `meta`.

### Angular feature areas (`frontend/src/app/features`)

`tickets`, `dashboard`, `kb`, `notifications`, `teams`, `sla`, `analytics`, `insights`, `audit`, `admin`, `auth`, `system`;
shared shell in `layout/`, application-wide services in `core/`, reusable pieces in `shared/`.

### Database (30 tables)

Identity and access (`users`, `user_roles`, `user_permissions`, `teams`, `team_memberships`); tickets (`tickets`,
`ticket_comments`, `ticket_events`, `ticket_links`, `ticket_tags`, `ticket_categories`); SLA (`business_calendars` and its
days/holidays, `sla_policies`, `ticket_sla`); knowledge base (`knowledge_articles`, revisions, tags, feedback); notifications;
platform (`audit_events`, `app_settings`, `idempotency_keys`, `scheduler_state`); sessions (Spring Session). Diagram:
[docs/database.md](docs/database.md).

## AI: what exists and what does not

| Capability | In this release |
|---|---|
| AI status and admin switch, usage-limit configuration, safety design | Built ([docs/ai-architecture.md](docs/ai-architecture.md)) |
| Knowledge-base recommendations | Built with PostgreSQL full-text search (no language model), only articles the user may read |
| Recurring-problem insights | Built as real statistics (categories, keywords, knowledge-base gaps) |
| Provider adapter; ticket triage, summaries, suggested replies, natural-language search | **Not built.** Endpoints answer `503 AI_UNAVAILABLE`; no fake or mock output exists |

API keys are read only from backend environment variables and never sent to the browser. Without a key everything else works.

## API documentation

Overview of the endpoints, error format and conventions: [docs/api-overview.md](docs/api-overview.md). With the `dev` profile the
backend also serves Swagger UI at `http://localhost:8080/swagger-ui.html` and the OpenAPI document at `/v3/api-docs`.

## Prerequisites

| Required | Version |
|---|---|
| JDK | 21 or newer (a JDK, not a JRE) |
| Node.js and npm | Node 22 LTS (22.22.3 or newer) with npm 10 |
| PostgreSQL | 16, from Docker or installed natively |

| Optional | For |
|---|---|
| Docker Desktop / Docker Engine with Compose v2 | the easiest database, the full-stack run, backend integration tests |
| Git, VS Code | version control, editing |
| An SMTP server | outgoing e-mail (without it, notifications stay in the app) |
| An LLM provider key | nothing yet: the adapter is not built |

Maven is **not** required (the wrapper downloads 3.9.11). Redis is not used. Step-by-step Windows installation with `winget`:
[docs/development.md](docs/development.md#1-tools-and-versions). On Windows you can check your machine with
`powershell -ExecutionPolicy Bypass -File .\scripts\check-prerequisites.ps1`.

## Run locally

Windows PowerShell shown; on macOS/Linux use `cp` and `./mvnw`.

```powershell
# 1. configuration: copy the template and fill in OPSDESK_DB_PASSWORD and OPSDESK_SEED_PASSWORD
Copy-Item .env.example .env
notepad .env

# 2. database (Docker Desktop running)
docker compose up -d db

# 3. backend, http://localhost:8080  (first run downloads Maven and the libraries)
cd backend
$env:SPRING_PROFILES_ACTIVE = "dev"
.\mvnw.cmd spring-boot:run
```

```powershell
# 4. frontend, http://localhost:4200 (second terminal)
cd frontend
npm ci
npm start
```

Sign in at <http://localhost:4200> as `admin@demo.example` with the value of `OPSDESK_SEED_PASSWORD`. The `dev` profile creates
demo accounts for every role (`lead@`, `agent@`, `emma@` (employee), `auditor@` ... `@demo.example`), tickets and articles on
the first start. The `prod` profile never creates demo data. Details, the account table and troubleshooting:
[docs/development.md](docs/development.md).

## Configuration

All settings are environment variables; names, meaning and defaults are in [.env.example](.env.example) and the reference table in
[docs/deployment.md](docs/deployment.md#3-configuration-reference). The ones you must set yourself:

| Variable | When |
|---|---|
| `OPSDESK_DB_PASSWORD` | always |
| `OPSDESK_SEED_PASSWORD` | development, to get demo accounts |
| `OPSDESK_PUBLIC_URL`, `OPSDESK_CORS_ALLOWED_ORIGINS` | production (your exact `https://` address) |
| `OPSDESK_BOOTSTRAP_ADMIN_EMAIL`, `OPSDESK_BOOTSTRAP_ADMIN_PASSWORD` | production, first start only |
| `OPSDESK_SMTP_*`, `OPSDESK_AI_*` | optional |

`SPRING_PROFILES_ACTIVE` selects `dev` (plain-http cookies, Swagger, demo data allowed) or `prod` (hardened). The `.env` file
never goes into Git.

## Tests

```powershell
cd backend;  .\mvnw.cmd test              # unit tests
cd backend;  .\mvnw.cmd verify            # + integration tests (Testcontainers: Docker must be running)
cd frontend; npm test                     # unit tests (Vitest)
cd frontend; npm run e2e:install; npm run e2e   # Playwright against a running stack (see docs/development.md)
```

## Build

```powershell
cd backend;  .\mvnw.cmd -DskipTests package    # backend\target\opsdesk-backend-1.0.0.jar
cd frontend; npm run build                      # frontend\dist\opsdesk-frontend\browser
```

## Docker

```powershell
docker compose up -d db            # database only
docker compose up -d --build       # database + backend + web server on http://localhost:8080
docker compose ps                  # health
docker compose logs -f backend
docker compose down                # stop (add -v to delete the database volume)
```

The web port is published on `127.0.0.1` only. Put an HTTPS proxy in front for any real use
([docs/deployment.md](docs/deployment.md)); the images and compose file have **not** been built or run by the author.

## Documentation

| Document | Contents |
|---|---|
| [docs/status.md](docs/status.md) | What is built, what is not, how it was verified |
| [docs/development.md](docs/development.md) | Install, run, test, troubleshoot (Windows-first) |
| [docs/deployment.md](docs/deployment.md) | Production configuration, HTTPS, backups, migrations, CI/CD |
| [docs/architecture.md](docs/architecture.md) | Modules, request flow, jobs, profiles |
| [docs/database.md](docs/database.md) | Schema, relationship diagram |
| [docs/permission-matrix.md](docs/permission-matrix.md) | Roles and permissions |
| [docs/ticket-lifecycle.md](docs/ticket-lifecycle.md) | States and transitions |
| [docs/security.md](docs/security.md) | Authentication, CSRF, CORS, rate limits, headers |
| [docs/sla.md](docs/sla.md), [notifications.md](docs/notifications.md), [kb.md](docs/kb.md), [metrics.md](docs/metrics.md) | The business modules |
| [docs/ai-architecture.md](docs/ai-architecture.md) | AI design and safety decisions |
| [docs/api-overview.md](docs/api-overview.md) | Endpoints and conventions |
| [docs/frontend.md](docs/frontend.md) | Angular structure, state, theming |

## Known limitations and future improvements

See [docs/status.md](docs/status.md#5-rough-edges-and-limitations). In short: no AI provider adapter yet, no attachments, no
password reset by e-mail, MFA or SSO, one backend instance is the supported shape, and the Docker images and CI workflow are
untested. Third-party licences: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
