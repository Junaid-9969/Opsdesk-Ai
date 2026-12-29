# Ticket lifecycle

The rules below are implemented in one place — `TicketWorkflow` (backend) — and enforced for every API call. The API also returns
the transitions that are legal *right now* for the current user (`allowedTransitions` in the ticket detail), and the UI only
offers those buttons. The UI is a convenience; the backend is the rule.

## Statuses

| Status | Meaning | Open? |
|---|---|:--:|
| `NEW` | Raised, nobody owns it yet | yes |
| `TRIAGED` | Somebody owns it (assigning a new ticket triages it) | yes |
| `IN_PROGRESS` | Being worked on | yes |
| `WAITING_FOR_USER` | The team needs information from the requester; the **resolution SLA clock is paused** | yes |
| `RESOLVED` | A fix is offered; the requester can confirm or reopen | no |
| `CLOSED` | Final. A problem that returns after this is a **new** ticket | no |
| `REOPENED` | The requester said "not fixed" | yes |

```mermaid
stateDiagram-v2
    [*] --> NEW
    NEW --> TRIAGED: mark as triaged / accept / assign
    TRIAGED --> IN_PROGRESS: start work
    TRIAGED --> WAITING_FOR_USER: ask requester
    IN_PROGRESS --> WAITING_FOR_USER: ask requester
    WAITING_FOR_USER --> IN_PROGRESS: resume (also when the requester replies)
    IN_PROGRESS --> RESOLVED: resolve (summary required)
    WAITING_FOR_USER --> RESOLVED: resolve (summary required)
    RESOLVED --> CLOSED: confirm / close / auto-close
    RESOLVED --> REOPENED: reopen (reason required)
    REOPENED --> IN_PROGRESS: resume
    REOPENED --> WAITING_FOR_USER: ask requester
    CLOSED --> [*]
```

## Transitions, wording and requirements

| From | To | Staff sees | Requester sees | Needs |
|---|---|---|---|---|
| `NEW` | `TRIAGED` | Mark as triaged | – | |
| `TRIAGED` | `IN_PROGRESS` | Start work | – | an assignee (the acting agent is assigned if there is none) |
| `TRIAGED`, `IN_PROGRESS`, `REOPENED` | `WAITING_FOR_USER` | Ask requester for information | – | a message to the requester |
| `WAITING_FOR_USER`, `REOPENED` | `IN_PROGRESS` | Resume work | – | |
| `IN_PROGRESS`, `WAITING_FOR_USER` | `RESOLVED` | Resolve ticket | – | a **resolution summary** (shown to the requester) |
| `RESOLVED` | `CLOSED` | Close ticket | Confirm resolution | |
| `RESOLVED` | `REOPENED` | Reopen ticket | Reopen request | a reason; the requester only within the reopen window |

Everything else is refused: an edge that does not exist → `409 INVALID_STATE_TRANSITION`; a legal edge the caller may not use →
`403`; a requester after the reopen window → `422 BUSINESS_RULE_VIOLATION`; any change to a closed ticket → `409`.

**Staff** means an administrator, the ticket's assignee, or a member of the ticket's team (with the `TICKET_TRANSITION` permission).
**The requester** may only confirm or reopen a resolved ticket.

### Automatic changes

* Assigning an unassigned `NEW` ticket (including *Accept ticket*) moves it to `TRIAGED`.
* A public reply by the requester on a `WAITING_FOR_USER` ticket moves it back to `IN_PROGRESS`.
* `RESOLVED` tickets that nobody confirmed or reopened are **closed automatically** after `workflow.auto_close_after_days`
  (default 5; `0` switches this off). The history records `AUTO_CLOSED` with the system as actor.
* The requester may reopen for `workflow.reopen_window_days` after resolution (default 7; `0` = never).

## Priority

Requesters give **impact** and **urgency**; the priority follows the classic ITIL matrix. Staff may override it with a reason, which
is recorded in the history.

| | urgency low | urgency medium | urgency high |
|---|---|---|---|
| **impact high** | Medium | High | Critical |
| **impact medium** | Low | Medium | High |
| **impact low** | Low | Low | Medium |

The priority selects the SLA policy ([sla.md](sla.md)).

## History is a guarantee, not a feature

Every change writes an entry to `ticket_events`; comments go to `ticket_comments`. A database trigger rejects `UPDATE` and `DELETE` on
both tables, so the record cannot be rewritten — not by the application, not by an administrator's SQL console. Entries carry a
visibility: **internal** entries (internal notes and what only staff need to see) are never returned to the requester. Lifecycle
events are also mirrored into the organisation-wide audit trail; comment text never is.

Event types: `CREATED`, `STATUS_CHANGED`, `ASSIGNED`, `REASSIGNED`, `UNASSIGNED`, `TEAM_CHANGED`, `PRIORITY_CHANGED`,
`CATEGORY_CHANGED`, `FIELDS_UPDATED`, `COMMENT_ADDED`, `INTERNAL_NOTE_ADDED`, `LINK_ADDED`, `LINK_REMOVED`, `SLA_WARNING`,
`SLA_BREACHED`, `SLA_PAUSED`, `SLA_RESUMED`, `RESOLVED`, `CLOSED`, `AUTO_CLOSED`, `REOPENED` (and `ATTACHMENT_ADDED/REMOVED`, reserved
for the attachment feature).

## A typical journey (this is what the end-to-end test does)

1. Emma (employee) opens a *Hardware* incident: impact high, urgency medium → priority **High**; the category routes it to the
   *Service Desk* team; the SLA clocks start; the team's agents are notified.
2. Ann (agent) opens it, chooses **Accept ticket** → it is assigned to her and becomes `TRIAGED`; she chooses **Start work** →
   `IN_PROGRESS`.
3. Ann writes an **internal note** for colleagues and a **public reply** for Emma. Emma sees only the reply.
4. Ann chooses **Resolve ticket** and must describe the fix. Emma is notified.
5. Emma chooses **Confirm resolution** → `CLOSED`. Every step is in the history, oldest first.
