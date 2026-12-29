# Notifications

OpsDesk AI tells people about what happens to tickets in three ways: **in-app notifications** (a list with an unread
counter), **live updates** over a WebSocket (so open pages refresh by themselves) and an optional **e-mail** copy.
In-app rows are the source of truth; the other two are conveniences that never create or hide information.

## Who is told what

A notification is planned by one pure function (`NotificationPlanner`) from the event and the people involved.
General rules, then the matrix.

* The person who caused the change is **never** notified about it. Disabled accounts are never notified.
* Nobody receives two notifications for one event; the first matching rule wins.
* The requester never hears about internal notes, internal attachments or SLA clocks.
* Texts contain the ticket number, the ticket title and status names — **never the text of a comment**, so a notification
  cannot leak internal content. Titles are at most 200 and bodies at most 500 characters, on a single line.
* "Assignee, else leads" means: the assignee when that account is active, otherwise the team's active team leads.

| Event | Type | Recipients |
|---|---|---|
| Ticket created | `TICKET_CREATED` | active agents and team leads of the ticket's team |
| Assigned (nobody before) | `TICKET_ASSIGNED` | the new assignee, and the requester ("an agent picked up your request") |
| Reassigned | `TICKET_REASSIGNED` | the new assignee ("assigned to you") and the previous assignee ("no longer assigned") |
| Unassigned | `TICKET_REASSIGNED` | the previous assignee |
| Team changed, assignee unchanged | — | nobody (open pages refresh through the live update) |
| Public comment by the requester | `COMMENT_ADDED` | assignee, else leads |
| Public comment by staff | `AGENT_RESPONSE` | the requester; plus `COMMENT_ADDED` to the assignee if that is somebody else |
| Internal note | `COMMENT_ADDED` | assignee, else leads — never the requester |
| Status changed by a person | `STATUS_CHANGED` | requester and assignee |
| … to `RESOLVED` | `TICKET_RESOLVED` | the requester (instead of a status change); the assignee gets `STATUS_CHANGED` |
| … to `REOPENED` | `TICKET_REOPENED` | assignee, else leads; the requester gets `STATUS_CHANGED` unless they reopened it |
| Status changed automatically because of a person's action (NEW → TRIAGED on accept, reply resumes work) | — | nobody: the action's own event already notifies |
| Status changed by the system (auto-close) | `STATUS_CHANGED` | the requester only |
| SLA warning | `SLA_WARNING` | assignee, else leads |
| SLA breach | `SLA_BREACHED` | the assignee **and** the team's leads |
| Priority or field change, attachment added or removed | — | nobody; live update only |

### No duplicates

Every notification carries a *dedupe key*: type + ticket + the cause (comment id, event time, SLA deadline, assignee …).
The same event processed twice gives the same key; a different cause gives a different one. The database has a unique
constraint on (user, key) and the insert is `ON CONFLICT DO NOTHING`, and only a row that was really inserted is pushed
or mailed. A scheduled SLA check that runs twice, or a retried request, therefore cannot notify twice.

## Delivery guarantees

1. **Same transaction.** Rows are written while the ticket change is being saved, so they exist if and only if the change
   was committed. A rolled-back change leaves no notification and sends no push or e-mail.
2. **Never breaks the ticket.** The notification step runs behind a JDBC savepoint. If anything in it fails, only the
   notification work is undone, the error is logged and the ticket request succeeds.
3. **After commit** the delivery step pushes the live frames and hands e-mails to a small background pool.

## Settings

**Administration → Notifications** (`GET/PUT /api/v1/admin/notification-settings[/{type}]`, permission `SETTINGS_MANAGE`,
every change is audited as `NOTIFICATION_SETTINGS_CHANGED`) switches each of the ten types per channel:

* *In-app off* → no row is created for that type, and therefore no push and no e-mail either.
* *E-mail on* → an e-mail copy is attempted for rows of that type. The reference data enables it for `AGENT_RESPONSE`,
  `SLA_BREACHED`, `TICKET_ASSIGNED`, `TICKET_REASSIGNED` and `TICKET_RESOLVED`.

## E-mail — honest status

`notifications.email_status` says what really happened:

| Value | Meaning |
|---|---|
| `NONE` | e-mail was not wanted for this notification |
| `SENT` | an SMTP server accepted the message |
| `FAILED` | an SMTP server is configured but the message could not be handed over (the log line names the error class, never the address) |
| `LOG_ONLY` | **no SMTP server is configured**: nothing was sent, one INFO line says so |

SMTP is configured with `OPSDESK_SMTP_HOST`, `OPSDESK_SMTP_PORT`, `OPSDESK_SMTP_USER`, `OPSDESK_SMTP_PASSWORD`
(+ `OPSDESK_SMTP_AUTH`, `OPSDESK_SMTP_STARTTLS`), the sender with `OPSDESK_MAIL_FROM` and the link base with
`OPSDESK_PUBLIC_URL`. With `OPSDESK_SMTP_HOST` empty the application works fully; **Administration → System status** shows
`LOG_ONLY` for the e-mail channel. Messages are plain text: subject `[OpsDesk] <title>`, the one-line body and a link
`<OPSDESK_PUBLIC_URL>/tickets/<id>`. Line breaks are stripped from the subject (header-injection safe).

## Live updates (WebSocket)

`WS /api/v1/ws`, server → client only. The browser connects with its session cookie; there is no token in the URL.

* **Handshake**: the user must be signed in, and an `Origin` header must be the application's own origin or one of
  `OPSDESK_CORS_ALLOWED_ORIGINS` (exact match after normalising case and default ports). Requests without an `Origin`
  (not browser pages) pass this check but still need the session.
* **Frames** (JSON, shapes in `WsMessage` of the frontend API models):
  `{"type":"connected","userId":…}` once after connecting;
  `{"type":"notification","notification":{…},"unreadCount":n}` for each new notification;
  `{"type":"ticket.updated","ticketId":…,"ticketNumber":…,"change":"STATUS|ASSIGNMENT|COMMENT|FIELDS|SLA|ATTACHMENT|CREATED"}`
  — no ticket content, only the hint that the page should reload. Requesters do not receive these for internal comments,
  internal attachments or SLA events.
* **Limits**: at most 10 connections per user; anything the client sends longer than 64 bytes closes the connection; a
  slow client is dropped after 5 seconds or 64 KB of backlog (`ConcurrentWebSocketSessionDecorator`); buffers are 1 KB.
* **Housekeeping**: every 30 seconds each connection is pinged; connections of disabled users and of ended login sessions
  (sign-out, expiry, administrator revoke) are closed.
* **Fallback**: if the socket is unavailable the UI keeps working; it reloads the unread counter when a page is opened.

> **Limit to know about.** Pushes reach the connections open on the *same application instance*. With several instances
> behind a load balancer, a browser connected to another instance receives the update at its next refresh. (A shared
> channel such as PostgreSQL `LISTEN/NOTIFY` would remove this; it is not implemented.)

## API

| Method & path | Permission |
|---|---|
| `GET /api/v1/notifications?unreadOnly=&page=&size=` | signed in — own notifications, newest first |
| `GET /api/v1/notifications/unread-count` | signed in |
| `POST /api/v1/notifications/{id}/read` | signed in — someone else's id is `404` |
| `POST /api/v1/notifications/read-all` | signed in — idempotent |
| `GET /api/v1/admin/notification-settings` · `PUT …/{type}` | `SETTINGS_MANAGE` |

## Retention

Housekeeping (hourly, under an advisory lock) deletes read notifications after 90 days and any notification after 180 days.

## How this is tested

* Pure: `NotificationPlannerTest` (34 cases — every event type, actor excluded, unassigned tickets, internal notes,
  disabled people, requester who is also assignee, length and single-line rules, dedupe keys, live-update recipients),
  `SessionRegistryTest` (including 60 threads racing for 10 places), `OriginPolicyTest`, `MailComposerTest`.
* SQL on PostgreSQL 16: duplicate protection, paging order, own-data scoping, read/read-all idempotence, retention,
  settings upsert; the list and unread queries use the indexes (sub-millisecond on 300,000 rows).
* `NotificationsApiIT` (needs Docker): the flows end to end, `404` for foreign ids, the settings permission matrix,
  one row for a doubly delivered event, `LOG_ONLY` without SMTP.
* Not covered by an automated test here: a real WebSocket connection and a real SMTP server.
