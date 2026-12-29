# Database

PostgreSQL **16** (the schema uses only features of 14+; it is developed and tested against 16). The schema is owned by
**Flyway**: `backend/src/main/resources/db/migration`.

| Migration | Content |
|---|---|
| `V1__baseline_schema.sql` | All tables, constraints, indexes, the ticket-number sequence and the append-only triggers |
| `V2__reference_data.sql` | Reference data every installation needs: the *Service Desk* team, the default business calendar, default SLA policies, default application settings |

Rules for changing the schema: **never edit a migration that has been applied anywhere** — add `V3__…`, `V4__…`. Hibernate runs
with `ddl-auto=validate`, so a mismatch between the entities and the schema stops the application at start-up instead of
corrupting data. See [deployment.md](deployment.md#database-migrations-and-upgrades) for the safe-upgrade routine.

## Conventions

* Primary keys are UUIDs assigned by the application; ticket **numbers** (`OPS-001001`, …) come from a sequence.
* All timestamps are `timestamptz`; the application reads and writes **UTC** (the JVM time zone is pinned in `OpsDeskApplication`).
* Enumerations are `varchar` with `CHECK` constraints — readable in `psql`, portable.
* Tables that are edited concurrently carry a `version` column (optimistic locking).
* Users are **never deleted**, only disabled, so every historical record keeps its author.
* **History is append-only**: a trigger on `ticket_events`, `ticket_comments` and `audit_events` rejects `UPDATE` and `DELETE`,
  so a bug — or an administrator's SQL console — cannot rewrite what happened.
* Full-text search: `tickets` and `knowledge_articles` carry a generated `search_vector` (GIN index) used by the list search and
  the knowledge-base suggestions.

## Entity overview

```mermaid
erDiagram
    users ||--o{ user_roles : has
    users ||--o{ user_permissions : "extra permissions"
    users ||--o{ team_memberships : "member of"
    teams ||--o{ team_memberships : has
    teams ||--o{ ticket_categories : "default team of"
    ticket_categories ||--o{ tickets : classifies
    teams ||--o{ tickets : "works"
    users ||--o{ tickets : "requests"
    users |o--o{ tickets : "is assigned"
    tickets ||--o{ ticket_comments : has
    tickets ||--o{ ticket_events : "history"
    tickets ||--o{ ticket_tags : has
    tickets ||--o{ ticket_links : "relates to"
    tickets ||--o{ ticket_attachments : "reserved"
    tickets ||--o| ticket_sla : "clocks"
    sla_policies ||--o{ ticket_sla : "applied"
    business_calendars ||--o{ sla_policies : "used by"
    business_calendars ||--o{ business_calendar_days : has
    business_calendars ||--o{ business_calendar_holidays : has
    knowledge_articles ||--o{ kb_article_revisions : "revisions"
    knowledge_articles ||--o{ kb_article_tags : has
    knowledge_articles ||--o{ kb_feedback : "rated by"
    ticket_categories ||--o{ knowledge_articles : "grouped in"
    users ||--o{ notifications : receives
    tickets ||--o{ notifications : "about"
    users ||--o{ audit_events : "acts"
```

## Tables by area

| Area | Tables | Notes |
|---|---|---|
| Identity and access | `users`, `user_roles`, `user_permissions`, `teams`, `team_memberships` | Roles are bundles of permissions defined in code ([permission-matrix.md](permission-matrix.md)); `user_permissions` holds extra grants. A membership has a `team_role` (`MEMBER`/`LEAD`) |
| Tickets | `tickets`, `ticket_tags`, `ticket_comments`, `ticket_events`, `ticket_links`, `ticket_categories` | `ticket_comments` and `ticket_events` are append-only. Comments carry a visibility (`PUBLIC` or `INTERNAL`) |
| Attachments | `ticket_attachments` | **Reserved.** The table exists; upload/download endpoints and UI are not part of this release |
| SLA | `business_calendars`, `business_calendar_days`, `business_calendar_holidays`, `sla_policies`, `ticket_sla` | Clock calculations are described in [sla.md](sla.md) |
| Knowledge base | `knowledge_articles`, `kb_article_tags`, `kb_article_revisions`, `kb_feedback` | See [kb.md](kb.md) |
| Notifications | `notifications`, `notification_settings` | See [notifications.md](notifications.md) |
| AI | `ai_usage` | Per-user usage counters for the quota; filled when a provider is connected |
| Platform | `audit_events` (append-only), `app_settings`, `idempotency_keys`, `scheduler_state` | `scheduler_state` records the last run and last error of each job |
| Sessions | `spring_session`, `spring_session_attributes` | Spring Session JDBC: sessions survive a backend restart and are shared by several backend instances |

## Looking around in psql

```sql
-- the five newest tickets with requester and status
SELECT t.ticket_number, t.status, u.display_name AS requester, t.title
FROM tickets t JOIN users u ON u.id = t.requester_id
ORDER BY t.created_at DESC LIMIT 5;

-- what happened to one ticket
SELECT created_at, event_type, summary
FROM ticket_events WHERE ticket_id = (SELECT id FROM tickets WHERE ticket_number = 'OPS-001001')
ORDER BY created_at, id;

-- history really is append-only (this fails by design)
UPDATE ticket_events SET summary = 'x';
```

## Backups

The database is the only stateful part. Back it up with `pg_dump` (logical) or your platform's snapshots/point-in-time recovery
and **test a restore** — see [deployment.md](deployment.md#backups).
