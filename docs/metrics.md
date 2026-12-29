# Dashboards, metrics and reports

Every number on every dashboard comes from a SQL query against the live tables, computed per request. There are no
pre-aggregated rollups, no cached figures and no placeholder values. This page is the contract: what each number means
and exactly which tickets it counts, so a figure can be checked by hand.

## Endpoints

| Endpoint | Permission | Who it is for |
|---|---|---|
| `GET /api/v1/analytics/employee` | `ANALYTICS_PERSONAL` | Employee: my own tickets |
| `GET /api/v1/analytics/agent` | `TICKET_VIEW_TEAM` | Agent: my queue and my assignments |
| `GET /api/v1/analytics/team?teamId=&days=` | `ANALYTICS_TEAM` or `ANALYTICS_ORG` | Team lead: the team(s) they lead. Admin: any team, or the whole organisation when `teamId` is omitted |
| `GET /api/v1/analytics/admin?days=` | `ANALYTICS_ORG` | Admin: the organisation |
| `GET /api/v1/analytics/auditor` | `AUDIT_VIEW` | Auditor: audit-trail figures only (no ticket content) |
| `GET /api/v1/reports/tickets.csv?from=&to=&teamId=` | `ANALYTICS_TEAM` or `ANALYTICS_ORG` | CSV export of the tickets in scope |

`days` accepts 7 to 90 (default 30); anything else is a `400 VALIDATION_FAILED` on field `days`. The employee and agent
dashboards always use a 30-day window.

## Scope: whose tickets a dashboard counts

| Dashboard | Tickets counted |
|---|---|
| Employee | `requester_id` = me |
| Agent | assigned to me, or belonging to a team I am a member of (unassigned tickets appear only through their team) |
| Team lead | tickets of the teams they lead. With several led teams `teamId` is required (`400` otherwise). A team they do not lead is `403`; an unknown team is `404` |
| Admin | the whole organisation, or any single team |
| Auditor | no ticket scope: the audit trail and the count of SLA breaches only |

Scope is applied inside the SQL, not by filtering results afterwards, and the permission is re-checked in the service in
addition to the controller annotation.

## Definitions

**Time.** All time arithmetic is UTC. The application pins the JVM and the database session to UTC.
The reporting period is the last *N* UTC calendar days **including today**: `start = midnight UTC of (today − N + 1)`,
`end = midnight UTC after today`, and a timestamp is inside the period when `start <= ts < end`.

**Open ticket.** Status is not `RESOLVED` and not `CLOSED`. `REOPENED` counts as open. Reopening clears `resolved_at`, so
a reopened ticket is never counted as resolved.

**Overdue.** Open and (resolution clock `BREACHED`, or first-response clock `BREACHED` with no first response yet).
**At risk.** Open, not overdue, and either clock `AT_RISK`. A ticket whose first response was late but has since been
answered is not overdue because of that late response (it is reported through the compliance figure instead).

**SLA compliance %.** Over the *resolution clocks that concluded in the period* (`res_met_at` or `res_breached_at` inside
the period): `met / (met + breached) × 100`, one decimal. `null` when no clock concluded, which the UI shows as "no data"
rather than 100 %. Met and breached are mutually exclusive per SLA cycle.

**Average first response / resolution.** Calendar minutes (the SLA clock may pause outside business hours, these figures
deliberately do not): created → first response over tickets *created in the period* that have a first response; created →
resolved over tickets *resolved in the period*. One decimal, half-up; `null` when there is nothing to average.

**Open vs resolved (daily series).** Per UTC day: tickets created that day and tickets resolved that day. Every day of the
period is present; days without activity are zero.

**Distributions** (`statusDistribution`, `volumeByPriority`, `volumeByCategory`). Tickets *created in the period*, grouped
by their *current* status, priority or category. Status and priority always list every value in a fixed order (zero where
empty): `NEW, TRIAGED, IN_PROGRESS, WAITING_FOR_USER, REOPENED, RESOLVED, CLOSED` and `CRITICAL, HIGH, MEDIUM, LOW`.
Categories are ordered by count (descending) then name, top 10.

**Team backlog / open.** `backlog` is all open tickets of the team; `open` excludes those waiting for the user.

**Workload by agent.** Open tickets in scope grouped by assignee and status.

**Agent performance** (admin). Tickets are attributed to their *current* assignee. Reassignment therefore moves history
with the ticket; this is a documented simplification, not a bug.

**Recurring keywords.** Words in ticket titles of the period that occur in at least 2 tickets, counted once per ticket,
longer than 2 characters, English stop words removed. Computed with PostgreSQL full-text parsing (`simple` configuration).

**Knowledge-base gaps.** A (category, keyword) pair with at least 3 tickets in the period for which no *published*
article matches the keyword in the full-text index. These feed the "write an article" prompts for team leads.

**Attention queue.** Up to 10 open tickets that are not waiting for the user, ordered overdue → at-risk → priority →
creation time → id.

**Recent activity.** The latest ticket events: public events for requesters; staff also see internal events except on tickets
they requested themselves.

**Auditor figures.** Rolling 24 h / 7 d / 30 d event counts, the breakdown by action category (admin changes and permission
changes are their own categories) and the number of distinct tickets with a breached SLA clock in the last 30 days.

## CSV report

`GET /api/v1/reports/tickets.csv?from=YYYY-MM-DD&to=YYYY-MM-DD&teamId=<uuid>`

* Range: inclusive UTC dates, default the last 30 days, at most 366 days, `from <= to`. Violations are `400`.
* At most 50 000 rows. A larger result is refused with `422 BUSINESS_RULE_VIOLATION` (narrow the range) instead of
  producing a partial file.
* Columns: `ticketNumber, title, type, status, priority, category, team, requester, assignee, createdAt, firstResponseAt,
  resolvedAt, closedAt, reopenCount, firstResponseMinutes, resolutionMinutes, firstResponseSla, resolutionSla`.
  People appear by display name, never by e-mail address.
* UTF-8 with a byte-order mark (opens correctly in Excel), RFC 4180 quoting.
* **Formula-injection safe:** any cell that starts with `=`, `+`, `-`, `@`, a tab or a carriage return is prefixed with an
  apostrophe so a spreadsheet never evaluates ticket text as a formula.
* Streamed in keyset pages of 2 000 rows, so memory use does not grow with the size of the export.
* Every successful export writes a `REPORT_EXPORTED` audit event (who, range, team, row count). A refused export does not.
* Response headers: `Content-Disposition: attachment`, `Cache-Control: no-store`, `X-Content-Type-Options: nosniff`.

## How this was verified

* Pure unit tests: period arithmetic and bounds, metric math, zero-filling, scope construction, report range.
* The queries were executed against **PostgreSQL 16** with the real migrations, on a hand-built data set (14 tickets across
  five roles, with the expected value of every figure written down independently), plus boundary cases (midnight edges,
  period start/end), report safety (formula, comma, quote, newline and unicode cells; the 50 001-row limit) and the empty
  database. 382 checks, all passing.
* At scale: 20 000 generated tickets, every headline figure recomputed independently in the test and compared. Timings on
  the development sandbox: admin dashboard 57 ms (30 days) and 84 ms (90 days), team 50 ms, agent 48 ms, employee 18 ms,
  auditor 7 ms, a 20 000-row CSV in about 0.3 s.
* `AnalyticsApiIT` exercises the same endpoints through the real security chain (needs Docker, so it runs in CI and with
  `./mvnw verify` on a machine with Docker Desktop).

## Known limitations

* Figures are computed live on each request. That is comfortable at the tested size (tens of thousands of tickets); beyond
  hundreds of thousands, introduce a rollup table or materialised view for the daily series.
* Reopening a ticket starts a fresh SLA cycle, so a past period's compliance percentage can shift slightly when tickets
  inside it are later reopened.
* Averages use calendar minutes, not business-hours minutes (the SLA engine itself uses business calendars).
