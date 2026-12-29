# Service-level agreements (SLA)

OpsDesk AI measures two clocks for every ticket and tells people when a clock is at risk or missed. This page explains
exactly how the clocks run, so that a number on screen can always be checked by hand.

## Vocabulary

| Term | Meaning |
|---|---|
| **Policy** | Targets for one ticket type and one priority: first-response minutes, resolution minutes, escalation threshold (percent), and an optional business calendar. At most **one active policy per type and priority** (enforced by a unique partial index; the API answers `409` otherwise). |
| **Business calendar** | Time zone, a daily working window `[start, end)` that does not cross midnight, working weekdays (ISO 1 = Monday … 7 = Sunday) and holidays. A policy **without** a calendar counts wall-clock minutes, 24 × 7. |
| **First-response clock** | Starts at ticket creation. Never pauses. Stops at the first **public comment by staff** (not by the requester, not internal notes). Met when the response happens strictly before the deadline. |
| **Resolution clock** | Starts at creation. Pauses while the ticket is `WAITING_FOR_USER`, resumes when it leaves that state with the remaining time it had, finishes at `RESOLVED` or `CLOSED`, and restarts from zero when the ticket is `REOPENED`. |
| **States** | `ON_TRACK` → `AT_RISK` (threshold crossed) → `BREACHED` (deadline passed); `PAUSED` (resolution only); `MET` (finished in time); `NONE` (no policy applies). A breached clock stays breached, also when the ticket is resolved late. |

## How a deadline is computed

* Business time is counted on the calendar's own time zone, minute by minute inside the daily window, skipping non-working
  weekdays and holidays. Daylight-saving changes are handled because every window is converted to real elapsed time.
* A deadline that falls exactly on the closing time of a day is that closing time (not the next morning).
* The warning point is `threshold %` of the target, measured on the same calendar. Durations are floored to whole minutes.
* Pausing stores the minutes already consumed. Resuming sets `due = now + (target − consumed)` on the calendar.
* Changing the **priority** of a running ticket recomputes only the clocks that are still running, with the new policy:
  minutes already consumed are kept, the new deadline uses the new targets and calendar. A clock that is already
  `MET`, `BREACHED` or finished is never touched. If the new deadline is already in the past the clock is breached at once.
* A ticket keeps a **snapshot** of its policy (name, targets, calendar). Editing a policy or a calendar later affects new
  tickets and later recomputations only; deadlines already stored on tickets are not rewritten.

### Worked example

Policy *Incident / High*: first response 30 min, resolution 480 min (one working day), calendar Mon–Fri 09:00–17:00 UTC,
threshold 80 %.

| When (UTC) | What happens | Result |
|---|---|---|
| Fri 16:45 | Ticket created | 15 minutes of Friday count, so first response is due Mon 09:15 and resolution Mon 16:45 (15 + 465 minutes) |
| Mon 09:10 | Agent writes a public comment | first response **MET** |
| Mon 11:00 | Agent sets `WAITING_FOR_USER` | 135 business minutes consumed, clock **PAUSED** |
| Tue 10:00 | Requester answers → `IN_PROGRESS` | resumes: due = Tue 10:00 + (480 − 135) = Tue 15:45 |
| Tue 15:45 | Nothing happened | `BREACHED`, `breachedAt` = Tue 15:45 exactly |

## The scheduled check

`SlaCheckService` runs every `OPSDESK_SCHEDULING_SLA_CHECK_DELAY` (default 60 s) under a PostgreSQL advisory lock, so only
one application instance runs it at a time. Each transition is **one conditional `UPDATE … RETURNING`**
(`WHERE state IN (…) AND due/warn condition`), so a row that was already moved — by a previous run, by another instance,
or by a ticket change in between — returns nothing and is skipped. Warnings and breaches are therefore recorded, and
notified, **exactly once**. Every transition adds an internal ticket event (`SLA_WARNING`, `SLA_BREACHED`) and publishes
a domain event that the notifications module turns into in-app notifications (and e-mail when SMTP is configured).
Check progress and the last error on **Administration → System status** (`scheduler.slaCheckLastRunAt`, `slaCheckLastError`).

If the application was down, the first run after the restart catches up with everything that became overdue; breach times
are the deadlines themselves (`breachedAt = dueAt`), not the time of the catch-up.

## API

| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/sla/policies` · `/api/v1/sla/calendars` | `SLA_VIEW` (agents, team leads, administrators) |
| POST | `/api/v1/sla/policies` · `/api/v1/sla/calendars` | `SLA_MANAGE` (administrators; can be granted to a team lead) |
| PUT | `/api/v1/sla/policies/{id}` · `/api/v1/sla/calendars/{id}` | `SLA_MANAGE` |

Policies and calendars cannot be deleted — tickets refer to them. Retire a policy by saving it as inactive.
Every change is written to the audit trail (`SLA_POLICY_CREATED/UPDATED`, `CALENDAR_CREATED/UPDATED`) with the old and new values.

## Reference data

Migration `V2__reference_data.sql` creates the calendar *Standard business hours* (Mon–Fri 09:00–17:00 UTC) and eight
policies (incident and service request × four priorities). They are working defaults, not secrets or demo data — review
them before go-live (**Administration → SLA**).

## What is deliberately not supported

* Per-customer or per-category SLAs (policy = ticket type × priority).
* Recurring holiday rules ("every 25 December"); holidays are explicit dates, at most 366 per calendar.
* Working windows that cross midnight (split a night shift into its own calendar with a window inside one day).
* Retro-fitting tickets that were created while no policy applied (`NONE` rows stay `NONE`).

## How this is tested

* `BusinessTimeTest`, `SlaClockPlannerTest`, `SlaStateEvaluatorTest` (69 tests) cover the arithmetic and every
  pause/resume/restart/re-prioritise rule as pure functions; `SlaPolicyValidatorTest`, `CalendarValidatorTest` the input rules.
* `SlaApiIT` (needs Docker) drives policies, calendars, a pause/resume cycle and the scheduled check through the API.
* The statements of the check job were also run against PostgreSQL 16, including two connections racing for the same row.
