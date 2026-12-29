# Architecture

OpsDesk AI is an IT service-desk platform: employees raise tickets, agents work them against SLA clocks, team leads
watch their teams, administrators run the system and auditors read the audit trail. It is built as **one Angular
single-page app** and **one Spring Boot application** (a modular monolith) on **one PostgreSQL database**.

```mermaid
flowchart LR
    Browser["Browser<br/>Angular SPA"] -->|"HTTPS: static files, /api/v1/**, WebSocket"| Web["nginx<br/>(frontend container)"]
    Web -->|"/api/** incl. WebSocket upgrade"| API["Spring Boot backend<br/>modular monolith"]
    API -->|"JDBC / JPA"| DB[("PostgreSQL 16<br/>data, sessions, jobs state")]
    API -.->|"optional"| SMTP["SMTP server"]
    API -.->|"optional, backend only"| AI["AI provider<br/>(not connected in this release)"]
```

In development there is no nginx: `ng serve` serves the app on `:4200` and proxies `/api` (including the WebSocket) to the
backend on `:8080` (`frontend/proxy.conf.json`). In both cases the browser talks to **one origin**, so the session cookie
needs no cross-site settings and CORS is not involved.

## Why a modular monolith

One deployable unit keeps transactions simple (a status change, its history row, its SLA update and its audit row commit
together or not at all), makes local development a single process, and still gives clean seams: every business area is a
package with its own services, tables and tests, and modules talk to each other through services and **domain events**
rather than through each other's tables.

## Backend modules (`backend/src/main/java/com/opsdesk`)

| Package | Responsibility |
|---|---|
| `tickets` | The kernel: ticket aggregate, **state machine** (`TicketWorkflow`), priority matrix, visibility rules (`TicketVisibility`), comments, history events, links, search (PostgreSQL full-text), auto-close job |
| `sla` | Business calendars, SLA policies, per-ticket clocks (first response, resolution) with pause while waiting for the requester, breach detection job |
| `kb` | Knowledge base: articles, revisions, publishing workflow, feedback, full-text search |
| `notifications` | In-app notifications, who-is-told-what planning, WebSocket live updates, optional e-mail delivery |
| `analytics` | Real-query dashboards per role and the CSV report; every metric is defined in [metrics.md](metrics.md) |
| `ai` | AI status and availability, knowledge-base recommendations, recurring-problem statistics; the provider seam is described in [ai-architecture.md](ai-architecture.md) |
| `admin` | Users, teams, categories, settings, audit search/export, system status, first-administrator bootstrap, **development-only** demo data seeder |
| `auth`, `security` | Sign-in/out, session, CSRF, CORS, roles and permissions, password policy, login throttling |
| `audit` | The append-only audit trail service |
| `idempotency` | `Idempotency-Key` handling for ticket and comment creation |
| `jobs` | Safe execution of scheduled jobs (cluster-wide lock, error capture) and housekeeping |
| `common`, `config`, `meta` | Error model, correlation ids, paging, JDBC helpers, typed configuration, the public `/meta/config` the frontend reads at start-up |

### Data access

* **JPA/Hibernate** only for the small aggregates that benefit from it (users, teams, tickets, categories). Hibernate never
  creates or alters tables (`ddl-auto=validate`); **Flyway** owns the schema (`db/migration`).
* **`JdbcClient` with explicit SQL** for reads that join many tables (lists, dashboards, search, reports), so the queries
  are visible, reviewable and tuned with indexes.
* Open-session-in-view is off; controllers return DTO records, never entities.

### How a request is processed

1. `CorrelationIdFilter` assigns/echoes `X-Correlation-Id` (it appears in every log line and in every error body).
2. Spring Security: session cookie → authentication, **CSRF check** for unsafe methods, CORS for the exact configured origins.
3. `UserRefreshFilter` reloads the user from the database on every request, so a disabled account or a changed role takes
   effect on the very next request (no stale permissions, nothing to invalidate).
4. The controller method is guarded by `@PreAuthorize("hasAuthority('…')")`.
5. The service applies **resource-level rules** (`TicketVisibility`): a ticket the caller may not see answers **404**, so ids
   cannot be probed.
6. Changes run in one transaction: state change + history event + SLA update + audit row; domain events then trigger the
   side effects (notifications are delivered **after commit**).
7. Errors leave through one handler as the uniform `ApiError` body; no stack traces, no internals.

### Events

Ticket changes publish `TicketDomainEvent`s. Listeners that must commit with the change (SLA bookkeeping) run synchronously
in the same transaction; listeners that only react once the change is durable (notification delivery, live updates) use
`@TransactionalEventListener(AFTER_COMMIT)`. A failing notification can therefore never roll back a ticket change.

### Background jobs

| Job | Schedule | Purpose |
|---|---|---|
| `SlaCheckJob` | every minute (`opsdesk.scheduling.sla-check-delay`) | Marks clocks that passed their due time as breached and raises the matching notifications |
| `AutoCloseJob` | every 10 minutes (`opsdesk.scheduling.auto-close-cron`) | Closes tickets that stayed `RESOLVED` longer than the setting `workflow.auto_close_after_days` (default 5; 0 = never), at most 200 per run |
| `HousekeepingJob` | hourly at minute 15 (`opsdesk.scheduling.housekeeping-cron`) | Deletes read notifications after 90 days and any notification after 180 days; deletes expired idempotency keys |
| Spring Session cleanup | every 5 minutes | Removes expired sessions from the `spring_session` tables |
| `WebSocketSweepJob` | every 30 s | Pings and removes dead WebSocket connections |

Every job runs through `JobRunner`: a PostgreSQL **advisory lock** guarantees one execution at a time even with several
backend instances; failures are caught, logged and written to `scheduler_state.last_error` (shown on the admin system page);
each item is processed in its own transaction and is safe to process twice.

### Real-time updates

`/api/v1/ws` is a session-authenticated WebSocket (origin and sign-in are checked during the handshake; a user may hold a
limited number of connections). The server sends small JSON messages (`notification.created`, `ticket.updated`); the
frontend reacts by reloading the affected data. If the socket cannot connect (for example a proxy blocks it) the frontend
falls back to polling once a minute, so the application works either way.

## Frontend

Angular 22 standalone components with signals, lazy-loaded routes per feature, Angular Material (M3) plus a small design-token
layer for light and dark themes. See [frontend.md](frontend.md).

## Configuration and profiles

Everything environment-specific comes from environment variables (see `.env.example`); nothing secret is in the repository.

| Profile | For | Notable differences |
|---|---|---|
| *(none)* | – | Safe defaults: secure cookies, no Swagger, no seeding |
| `dev` | your machine | Cookies work on plain `http://localhost`, Swagger UI on, demo data **if** `OPSDESK_SEED_PASSWORD` is set |
| `prod` | deployment | Secure cookies always, HSTS, forwarded headers honoured, JSON logs, no Swagger, never seeds demo data |
| `test` | automated tests | Activated by the integration-test base class, which also switches the scheduler off and makes password hashing cheap (cost 4 instead of 12) |
