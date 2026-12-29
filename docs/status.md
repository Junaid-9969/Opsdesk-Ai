# Project status

What is finished, what is not, and what each claim rests on. Nothing in this file is stronger than the evidence behind it.

Release **1.0.0, first stage**: the complete service-desk core. The generative AI features and file attachments of the original
specification are **not** part of it (section 3).

## 1. The one thing to know first

The backend has been **compiled and unit-tested, but never started**. The environment this project was built in could not
download from Maven Central, so Maven never ran, no Spring application context was ever created, and the eight integration-test
classes were never executed. What *was* done instead is listed in section 4. The first `.\mvnw.cmd spring-boot:run` on your
machine is therefore the first real start of the backend. Expect that something small might need fixing (a mapping, a
property name, a version); if it does, the first `ERROR` line of the log names it, and
[development.md](development.md#9-troubleshooting) lists the usual suspects.

The frontend has been run in a real browser, but against a **stand-in API** that follows the same contract, not against the
real backend (section 4).

## 2. What is built

| Area | What works | Details |
|---|---|---|
| **Sign-in and sessions** | JSON sign-in, `HttpOnly` session cookie stored in PostgreSQL (Spring Session JDBC), CSRF cookie + header, exact-origin CORS, per-account and per-address sign-in throttling, password policy, forced password change, sign-out | [security.md](security.md) |
| **Roles and permissions** | Employee, Agent, Team lead, Admin, Auditor: 31 permissions enforced on every endpoint (`@PreAuthorize`) plus resource-level rules; a ticket you may not see answers `404` | [permission-matrix.md](permission-matrix.md) |
| **Tickets** | Incidents and service requests, impact x urgency priority matrix, state machine (`NEW`, `TRIAGED`, `IN_PROGRESS`, `WAITING_FOR_USER`, `RESOLVED`, `CLOSED`, `REOPENED`), accept/assign, public replies and internal notes, tags, linked tickets, reopen window, auto-close, full-text search, filters, paging | [ticket-lifecycle.md](ticket-lifecycle.md) |
| **History and audit** | Append-only ticket history and audit trail (enforced by database triggers), audit search with CSV export | [database.md](database.md) |
| **SLA** | Business calendars with holidays, SLA policies, first-response and resolution clocks that pause while waiting for the requester, breach detection every minute, `AT_RISK` / `BREACHED` states shown to staff | [sla.md](sla.md) |
| **Notifications** | In-app notifications with a live bell (WebSocket, polling fallback), per-event rules set by the administrator, optional SMTP e-mail (without SMTP the e-mail part is recorded as `LOG_ONLY`) | [notifications.md](notifications.md) |
| **Knowledge base** | Articles with draft / published / archived, revisions, staff-only visibility, feedback votes, full-text search | [kb.md](kb.md) |
| **Dashboards and analytics** | A different dashboard for each role, team and organisation analytics, recurring-problem statistics; every figure comes from a real query and is defined in a doc | [metrics.md](metrics.md) |
| **Administration** | Users, teams, categories, settings, notification rules, SLA policies, system status (database, jobs, AI state) | [architecture.md](architecture.md) |
| **Background jobs** | SLA check, auto-close, housekeeping, session cleanup, WebSocket sweep; safe with several instances through a PostgreSQL advisory lock | [architecture.md](architecture.md#background-jobs) |
| **Interface** | 25 lazy-loaded routes, light/dark/system theme without a flash, responsive layouts, self-hosted fonts, reduced-motion support | [frontend.md](frontend.md) |
| **Delivery** | Docker Compose (database, backend, nginx), multi-stage images running as non-root, GitHub Actions (backend, frontend, end-to-end), Dependabot, strict CSP and security headers | [deployment.md](deployment.md) |

Size, for orientation: 283 Java classes (about 17,500 lines) with 19 controllers exposing 76 endpoints, 30 tables, 85 TypeScript
files in the frontend (about 8,500 lines) and 25 routes.

Development-only demo data (nine accounts, a set of tickets and articles) is created only by the `dev` profile, only into an
empty database and only when `OPSDESK_SEED_PASSWORD` is set. The `prod` profile refuses to create it.

## 3. What is not built

| Part of the specification | State in this release |
|---|---|
| **AI A: ticket triage suggestions** | Not built. The endpoint exists and answers `503 AI_UNAVAILABLE`; the ticket page says so. |
| **AI B: knowledge-base recommendation** | Built **without a language model**: PostgreSQL full-text retrieval over the articles the caller may read, shown as "found by full-text search". Responses say `aiAssisted: false`. |
| **AI C: incident summaries** | Not built (`503 AI_UNAVAILABLE`). |
| **AI D: suggested replies** | Not built (`503 AI_UNAVAILABLE`). Nothing is ever sent without an agent. |
| **AI E: natural-language search** | Not built: the endpoint answers `503 AI_UNAVAILABLE` and there is no search-box UI for it. The normal full-text search and filters work. |
| **AI F: recurring-problem insights** | The **statistical** part is built and real (top categories, repeated keywords, knowledge-base gaps). The AI interpretation on top of it is not. |
| **The AI provider adapter** | Not built. Configuration (`OPSDESK_AI_*`), the availability/status logic, the admin switch, the usage table and the safety design exist ([ai-architecture.md](ai-architecture.md)); no code calls a model. Entering a key today changes nothing. There is no mock model and no fake output anywhere. |
| **Attachments and S3-compatible storage** | Not built. The `ticket_attachments` table and the `TICKET_ATTACH` permission exist; there are no endpoints, no storage code and no UI. |
| Password reset by e-mail, MFA, SSO | Not built. An administrator resets a password; the sign-in page says so. |
| Redis | Not used and not needed: sessions live in PostgreSQL, the throttling is in memory per instance. |

The application works completely without the missing parts: nothing else depends on them.

## 4. How it was checked

**Ran here, and passed**

| Check | What was done | Result |
|---|---|---|
| Backend compiles | `javac --release 21` over all main and test sources (283 + 58 files) against the sources of Spring Boot 4.1.2, Spring Framework 7, Spring Security 7.1, Spring Data, Jackson 3, JUnit 6 | 0 diagnostics in the project's files |
| Backend unit tests | The 44 unit-test classes (510 tests) were run with the JUnit launcher, outside Maven | 510 of 510 passed |
| Database migrations and SQL | `V1` and `V2` applied to a real PostgreSQL 16; the SQL behind the lists, search, dashboards, SLA, notifications, audit and knowledge base executed against test data through JDBC; the append-only triggers provoked on purpose | behaved as designed |
| Frontend unit tests | `npm test` (Vitest, 125 tests in 18 files) | passed |
| Frontend production build | `npm run build` with the size budgets | passed |
| Frontend in a browser | Chromium (Playwright) against a stand-in API that follows the contract, for all five roles: sign-in, ticket life cycle, permissions, theme, phone/tablet/desktop widths, WebSocket, CSRF, strict CSP | passed |
| End-to-end suite | The shipped suite in `frontend/e2e` (18 steps, three files) run against the stand-in API through the real nginx configuration | passed |
| nginx | `nginx -t`; sign-in address and scheme handling tested with a real nginx and spoofed `X-Forwarded-*` headers from trusted and untrusted peers | passed |
| Compose file | `docker compose config` | valid |
| Dependencies of the frontend | `npm audit` | 0 known vulnerabilities (at packaging time) |
| The PowerShell helper | `scripts/check-prerequisites.ps1` parsed and run with PowerShell 7.5 on Linux, including simulated failures (no Java, old Java, no `javac`, old Node, bad `.env` values) | behaved as designed |

**Not run here**

| What | Why | What it means for you |
|---|---|---|
| Maven build (`mvnw verify`, `spring-boot:run`) | no access to Maven Central | The `pom.xml` has never been resolved. The first run downloads everything. |
| Starting the Spring application | follows from the above | Wiring problems (bean cycles, entity mappings checked by Hibernate's `validate`, property binding) would only show on first start. |
| The 8 integration-test classes (71 tests) | need Maven, a Spring context and Docker | Compiled only. They are the first thing to run: `.\mvnw.cmd verify` with Docker running. |
| The frontend against the real backend | the backend could not start here | The contract was written once and mirrored by hand; there is no automated contract test. A mismatch would show on first use. |
| Docker image builds, the full compose stack | no Docker daemon, Docker Hub unreachable | The Dockerfiles are untested. |
| GitHub Actions | not pushed anywhere | The workflow is valid YAML and has never run. |
| Vulnerability scan of the backend dependencies | no Maven Central | Dependabot will report on GitHub. |
| Deployment | no server | Nothing has been deployed. [deployment.md](deployment.md) describes the steps; they are untested. |
| Windows PowerShell 5.1, Windows paths | the helper was tested on Linux | The script avoids PowerShell-7-only features, but it has not run on Windows. |
| Load, soak and accessibility audits | not done | No performance figures are claimed. |

## 5. Rough edges and limitations

* **One backend instance** is the supported shape: sign-in throttling counters and WebSocket pushes are per instance
  ([deployment.md](deployment.md#scaling-and-limits)).
* The ticket list shows "New ticket" in the top bar and again in its page header.
* On the administrator dashboard a long duration value can wrap inside its tile.
* E-mail uses plain SMTP with the built-in message texts; there are no editable templates.
* Business-hours calculations use the calendar's own time zone and are described, with their edge cases, in [sla.md](sla.md).
* Demo data uses `@demo.example` addresses; they cannot receive mail.
* No licence is included. Add one (for example MIT) before publishing the repository if you want others to reuse the code.

## 6. Suggested order for the next stage

1. Run the backend and its integration tests on your machine, fix whatever the first start reveals, and run the Playwright suite
   against the real stack. This turns most of section 4's "not run" into "ran".
2. Push to GitHub and let the CI run; fix what the container builds reveal.
3. Deploy to a throw-away server following [deployment.md](deployment.md).
4. Add the AI provider adapter behind the existing seam ([ai-architecture.md](ai-architecture.md)): triage, summary and reply
   drafts first, natural-language search last.
5. Add attachments with the storage interface (local disk first, S3-compatible next).
