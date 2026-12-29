-- =====================================================================================
-- OpsDesk AI — baseline schema (PostgreSQL 14+; developed and tested on PostgreSQL 16)
--
-- Conventions
--   * Primary keys are UUIDs assigned by the application (gen_random_uuid() only as a safety net).
--   * Every timestamp is `timestamptz`; the application reads and writes UTC.
--   * Enumerations are stored as varchar with CHECK constraints (portable, easy to read in psql).
--   * Optimistic locking: tables that are edited concurrently carry a `version` column.
--   * History tables (ticket_events, ticket_comments, audit_events) are append-only: a trigger
--     rejects UPDATE and DELETE, so even a bug or an administrator's SQL console cannot rewrite history.
--   * Users are never deleted, only disabled, so historical records always keep their author.
--   * Reference data (default team, calendar, SLA policies, settings) lives in V2, not here.
-- =====================================================================================

-- -------------------------------------------------------------------------------------
-- Identity and access
-- -------------------------------------------------------------------------------------
CREATE TABLE users (
    id                    uuid         PRIMARY KEY,
    email                 varchar(254) NOT NULL,
    display_name          varchar(120) NOT NULL,
    password_hash         varchar(255) NOT NULL,
    status                varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    must_change_password  boolean      NOT NULL DEFAULT false,
    password_changed_at   timestamptz,
    last_login_at         timestamptz,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    version               bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'DISABLED'))
);
-- Emails are stored lower-cased by the application; the index makes that rule unbreakable.
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));
CREATE INDEX ix_users_status ON users (status);

-- A user can hold several roles. The role -> permission matrix is defined in code
-- (com.opsdesk.common.security.Role) and documented in docs/permission-matrix.md.
CREATE TABLE user_roles (
    user_id  uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role     varchar(24) NOT NULL,
    PRIMARY KEY (user_id, role),
    CONSTRAINT ck_user_roles_role CHECK (role IN ('EMPLOYEE', 'AGENT', 'TEAM_LEAD', 'ADMIN', 'AUDITOR'))
);

-- Permissions granted to one user on top of the permissions of their roles,
-- e.g. SLA_MANAGE for a team lead. Granting happens only through the admin API and is audited.
CREATE TABLE user_permissions (
    user_id     uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    permission  varchar(40) NOT NULL,
    PRIMARY KEY (user_id, permission)
);

-- -------------------------------------------------------------------------------------
-- Teams
-- -------------------------------------------------------------------------------------
CREATE TABLE teams (
    id           uuid         PRIMARY KEY,
    name         varchar(80)  NOT NULL,
    description  varchar(500),
    active       boolean      NOT NULL DEFAULT true,
    created_at   timestamptz  NOT NULL DEFAULT now(),
    updated_at   timestamptz  NOT NULL DEFAULT now(),
    version      bigint       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_teams_name_lower ON teams (lower(name));

CREATE TABLE team_memberships (
    team_id    uuid        NOT NULL REFERENCES teams (id) ON DELETE CASCADE,
    user_id    uuid        NOT NULL REFERENCES users (id),
    team_role  varchar(10) NOT NULL DEFAULT 'MEMBER',
    joined_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (team_id, user_id),
    CONSTRAINT ck_team_memberships_role CHECK (team_role IN ('MEMBER', 'LEAD'))
);
CREATE INDEX ix_team_memberships_user ON team_memberships (user_id);

-- -------------------------------------------------------------------------------------
-- Categories
-- -------------------------------------------------------------------------------------
CREATE TABLE ticket_categories (
    id              uuid         PRIMARY KEY,
    name            varchar(80)  NOT NULL,
    description     varchar(300),
    ticket_type     varchar(20),                       -- NULL = usable for incidents and service requests
    default_team_id uuid         REFERENCES teams (id),
    active          boolean      NOT NULL DEFAULT true,
    sort_order      integer      NOT NULL DEFAULT 0,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_ticket_categories_type CHECK (ticket_type IS NULL OR ticket_type IN ('INCIDENT', 'SERVICE_REQUEST'))
);
CREATE UNIQUE INDEX ux_ticket_categories_name_lower ON ticket_categories (lower(name));

-- -------------------------------------------------------------------------------------
-- Business calendars and SLA policies
-- -------------------------------------------------------------------------------------
CREATE TABLE business_calendars (
    id          uuid         PRIMARY KEY,
    name        varchar(80)  NOT NULL,
    timezone    varchar(60)  NOT NULL,                 -- IANA id, e.g. Asia/Kolkata
    start_time  time         NOT NULL,                 -- local wall-clock time in `timezone`
    end_time    time         NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    version     bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_business_calendars_window CHECK (end_time > start_time)
);
CREATE UNIQUE INDEX ux_business_calendars_name_lower ON business_calendars (lower(name));

CREATE TABLE business_calendar_days (
    calendar_id  uuid     NOT NULL REFERENCES business_calendars (id) ON DELETE CASCADE,
    iso_weekday  integer  NOT NULL,                    -- 1 = Monday ... 7 = Sunday
    PRIMARY KEY (calendar_id, iso_weekday),
    CONSTRAINT ck_business_calendar_days_range CHECK (iso_weekday BETWEEN 1 AND 7)
);

CREATE TABLE business_calendar_holidays (
    calendar_id   uuid         NOT NULL REFERENCES business_calendars (id) ON DELETE CASCADE,
    holiday_date  date         NOT NULL,
    name          varchar(100) NOT NULL,
    PRIMARY KEY (calendar_id, holiday_date)
);

CREATE TABLE sla_policies (
    id                             uuid         PRIMARY KEY,
    name                           varchar(120) NOT NULL,
    ticket_type                    varchar(20)  NOT NULL,
    priority                       varchar(10)  NOT NULL,
    business_calendar_id           uuid         REFERENCES business_calendars (id),   -- NULL = 24x7
    first_response_minutes         integer      NOT NULL,
    resolution_minutes             integer      NOT NULL,
    escalation_threshold_percent   integer      NOT NULL DEFAULT 80,
    active                         boolean      NOT NULL DEFAULT true,
    created_at                     timestamptz  NOT NULL DEFAULT now(),
    updated_at                     timestamptz  NOT NULL DEFAULT now(),
    version                        bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_sla_policies_type CHECK (ticket_type IN ('INCIDENT', 'SERVICE_REQUEST')),
    CONSTRAINT ck_sla_policies_priority CHECK (priority IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_sla_policies_targets CHECK (first_response_minutes > 0 AND resolution_minutes >= first_response_minutes),
    CONSTRAINT ck_sla_policies_threshold CHECK (escalation_threshold_percent BETWEEN 1 AND 99)
);
-- At most one *active* policy per ticket type and priority, so policy lookup is unambiguous.
CREATE UNIQUE INDEX ux_sla_policies_active ON sla_policies (ticket_type, priority) WHERE active;

-- -------------------------------------------------------------------------------------
-- Tickets
-- -------------------------------------------------------------------------------------
-- Ticket numbers come from a sequence, which is safe under concurrent inserts (gaps are possible
-- after a rollback and are harmless). The UNIQUE constraint below is the last line of defence.
CREATE SEQUENCE ticket_number_seq START WITH 1001 INCREMENT BY 1;

CREATE TABLE tickets (
    id                  uuid          PRIMARY KEY,
    ticket_number       varchar(20)   NOT NULL,
    title               varchar(200)  NOT NULL,
    description         text          NOT NULL,
    ticket_type         varchar(20)   NOT NULL,
    status              varchar(20)   NOT NULL DEFAULT 'NEW',
    priority            varchar(10)   NOT NULL,
    impact              varchar(10)   NOT NULL,
    urgency             varchar(10)   NOT NULL,
    category_id         uuid          NOT NULL REFERENCES ticket_categories (id),
    team_id             uuid          REFERENCES teams (id),
    requester_id        uuid          NOT NULL REFERENCES users (id),
    assignee_id         uuid          REFERENCES users (id),
    created_at          timestamptz   NOT NULL,
    updated_at          timestamptz   NOT NULL,
    first_response_at   timestamptz,
    resolved_at         timestamptz,
    closed_at           timestamptz,
    reopen_count        integer       NOT NULL DEFAULT 0,
    resolution_summary  text,
    version             bigint        NOT NULL DEFAULT 0,
    -- Full-text search over title (weight A) and description (weight B). Maintained by PostgreSQL.
    search_vector       tsvector GENERATED ALWAYS AS (
                            setweight(to_tsvector('english', coalesce(title, '')), 'A') ||
                            setweight(to_tsvector('english', coalesce(description, '')), 'B')
                        ) STORED,
    CONSTRAINT ux_tickets_number UNIQUE (ticket_number),
    CONSTRAINT ck_tickets_type CHECK (ticket_type IN ('INCIDENT', 'SERVICE_REQUEST')),
    CONSTRAINT ck_tickets_status CHECK (status IN ('NEW', 'TRIAGED', 'IN_PROGRESS', 'WAITING_FOR_USER', 'RESOLVED', 'CLOSED', 'REOPENED')),
    CONSTRAINT ck_tickets_priority CHECK (priority IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW')),
    CONSTRAINT ck_tickets_impact CHECK (impact IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT ck_tickets_urgency CHECK (urgency IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT ck_tickets_closed CHECK (closed_at IS NULL OR status = 'CLOSED')
);
CREATE INDEX ix_tickets_number_prefix ON tickets (ticket_number varchar_pattern_ops);
CREATE INDEX ix_tickets_requester ON tickets (requester_id, created_at DESC);
CREATE INDEX ix_tickets_assignee ON tickets (assignee_id, status) WHERE assignee_id IS NOT NULL;
CREATE INDEX ix_tickets_team_status ON tickets (team_id, status);
CREATE INDEX ix_tickets_status_priority ON tickets (status, priority);
CREATE INDEX ix_tickets_created ON tickets (created_at DESC);
CREATE INDEX ix_tickets_open_updated ON tickets (updated_at DESC) WHERE status NOT IN ('RESOLVED', 'CLOSED');
CREATE INDEX ix_tickets_resolved_at ON tickets (resolved_at) WHERE resolved_at IS NOT NULL;
CREATE INDEX ix_tickets_category ON tickets (category_id);
CREATE INDEX ix_tickets_search ON tickets USING gin (search_vector);

CREATE TABLE ticket_tags (
    ticket_id  uuid        NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    tag        varchar(30) NOT NULL,
    PRIMARY KEY (ticket_id, tag)
);
CREATE INDEX ix_ticket_tags_tag ON ticket_tags (tag);

-- Comments are append-only. visibility = INTERNAL marks a staff-only note.
CREATE TABLE ticket_comments (
    id           uuid         PRIMARY KEY,
    ticket_id    uuid         NOT NULL REFERENCES tickets (id),
    author_id    uuid         NOT NULL REFERENCES users (id),
    body         text         NOT NULL,
    visibility   varchar(10)  NOT NULL,
    ai_assisted  boolean      NOT NULL DEFAULT false,
    created_at   timestamptz  NOT NULL,
    CONSTRAINT ck_ticket_comments_visibility CHECK (visibility IN ('PUBLIC', 'INTERNAL'))
);
CREATE INDEX ix_ticket_comments_ticket ON ticket_comments (ticket_id, created_at);

-- Immutable lifecycle history: status changes, assignments, SLA events, resolution ...
CREATE TABLE ticket_events (
    id              uuid          PRIMARY KEY,
    ticket_id       uuid          NOT NULL REFERENCES tickets (id),
    event_type      varchar(30)   NOT NULL,
    actor_id        uuid          REFERENCES users (id),          -- NULL = the system (scheduler, auto-close)
    visibility      varchar(10)   NOT NULL DEFAULT 'PUBLIC',
    summary         varchar(500)  NOT NULL,
    details         text          NOT NULL DEFAULT '{}',          -- flat JSON object of strings
    correlation_id  varchar(64),
    created_at      timestamptz   NOT NULL,
    CONSTRAINT ck_ticket_events_visibility CHECK (visibility IN ('PUBLIC', 'INTERNAL'))
);
CREATE INDEX ix_ticket_events_ticket ON ticket_events (ticket_id, created_at);
CREATE INDEX ix_ticket_events_type_created ON ticket_events (event_type, created_at);
CREATE INDEX ix_ticket_events_actor ON ticket_events (actor_id, created_at DESC) WHERE actor_id IS NOT NULL;

CREATE TABLE ticket_links (
    ticket_id          uuid         NOT NULL REFERENCES tickets (id),
    related_ticket_id  uuid         NOT NULL REFERENCES tickets (id),
    link_type          varchar(12)  NOT NULL,
    created_by         uuid         NOT NULL REFERENCES users (id),
    created_at         timestamptz  NOT NULL,
    PRIMARY KEY (ticket_id, related_ticket_id),
    CONSTRAINT ck_ticket_links_distinct CHECK (ticket_id <> related_ticket_id),
    CONSTRAINT ck_ticket_links_type CHECK (link_type IN ('RELATED', 'DUPLICATE'))
);
-- A pair of tickets can be linked only once, in either direction.
CREATE UNIQUE INDEX ux_ticket_links_pair ON ticket_links (LEAST(ticket_id, related_ticket_id), GREATEST(ticket_id, related_ticket_id));
CREATE INDEX ix_ticket_links_related ON ticket_links (related_ticket_id);

CREATE TABLE ticket_attachments (
    id                  uuid          PRIMARY KEY,
    ticket_id           uuid          NOT NULL REFERENCES tickets (id),
    original_file_name  varchar(255)  NOT NULL,                  -- display only, never used as a path
    content_type        varchar(100)  NOT NULL,
    size_bytes          bigint        NOT NULL,
    storage_key         varchar(120)  NOT NULL,                  -- random, generated by the server
    sha256              varchar(64)   NOT NULL,
    internal            boolean       NOT NULL DEFAULT false,
    uploaded_by         uuid          NOT NULL REFERENCES users (id),
    uploaded_at         timestamptz   NOT NULL,
    deleted_at          timestamptz,
    deleted_by          uuid          REFERENCES users (id),
    CONSTRAINT ux_ticket_attachments_key UNIQUE (storage_key),
    CONSTRAINT ck_ticket_attachments_size CHECK (size_bytes >= 0)
);
CREATE INDEX ix_ticket_attachments_ticket ON ticket_attachments (ticket_id) WHERE deleted_at IS NULL;

-- -------------------------------------------------------------------------------------
-- SLA tracking: one row per ticket holding both clocks.
--
-- First-response clock: starts at creation, ends with the first public staff comment, never pauses.
-- Resolution clock:     runs while the ticket is open, pauses while WAITING_FOR_USER, restarts on reopen.
--                       "consumed" business minutes of earlier running segments are kept so that
--                       pausing, resuming and re-prioritising all reduce to: due = now + (target - consumed).
-- *_due_at and *_warn_at are plain instants, so the scheduler (and list filters) only compare timestamps.
-- -------------------------------------------------------------------------------------
CREATE TABLE ticket_sla (
    ticket_id                       uuid         PRIMARY KEY REFERENCES tickets (id),
    policy_id                       uuid         REFERENCES sla_policies (id),
    policy_name                     varchar(120),                     -- snapshot, survives policy edits
    calendar_id                     uuid         REFERENCES business_calendars (id),   -- NULL = 24x7
    escalation_threshold_percent    integer      NOT NULL DEFAULT 80,

    fr_target_minutes               integer,
    fr_due_at                       timestamptz,
    fr_warn_at                      timestamptz,
    fr_state                        varchar(10)  NOT NULL DEFAULT 'NONE',
    fr_met_at                       timestamptz,
    fr_breached_at                  timestamptz,
    fr_warned_at                    timestamptz,

    res_target_minutes              integer,
    res_consumed_minutes            integer      NOT NULL DEFAULT 0,
    res_segment_started_at          timestamptz,                       -- NULL while paused or finished
    res_due_at                      timestamptz,
    res_warn_at                     timestamptz,
    res_state                       varchar(10)  NOT NULL DEFAULT 'NONE',
    res_met_at                      timestamptz,
    res_breached_at                 timestamptz,
    res_warned_at                   timestamptz,
    paused_at                       timestamptz,

    updated_at                      timestamptz  NOT NULL DEFAULT now(),
    version                         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_ticket_sla_fr_state  CHECK (fr_state  IN ('NONE', 'ON_TRACK', 'AT_RISK', 'BREACHED', 'MET')),
    CONSTRAINT ck_ticket_sla_res_state CHECK (res_state IN ('NONE', 'ON_TRACK', 'AT_RISK', 'BREACHED', 'PAUSED', 'MET'))
);
CREATE INDEX ix_ticket_sla_fr_open  ON ticket_sla (fr_due_at)  WHERE fr_state  IN ('ON_TRACK', 'AT_RISK');
CREATE INDEX ix_ticket_sla_res_open ON ticket_sla (res_due_at) WHERE res_state IN ('ON_TRACK', 'AT_RISK');
CREATE INDEX ix_ticket_sla_fr_warn  ON ticket_sla (fr_warn_at)  WHERE fr_state  = 'ON_TRACK';
CREATE INDEX ix_ticket_sla_res_warn ON ticket_sla (res_warn_at) WHERE res_state = 'ON_TRACK';
CREATE INDEX ix_ticket_sla_res_state ON ticket_sla (res_state);

-- -------------------------------------------------------------------------------------
-- Knowledge base
-- -------------------------------------------------------------------------------------
CREATE TABLE knowledge_articles (
    id                 uuid          PRIMARY KEY,
    title              varchar(200)  NOT NULL,
    summary            varchar(500)  NOT NULL,
    content            text          NOT NULL,
    category_id        uuid          REFERENCES ticket_categories (id),
    status             varchar(12)   NOT NULL DEFAULT 'DRAFT',
    audience           varchar(8)    NOT NULL DEFAULT 'ALL',
    author_id          uuid          NOT NULL REFERENCES users (id),
    current_version    integer       NOT NULL DEFAULT 1,
    helpful_count      integer       NOT NULL DEFAULT 0,
    not_helpful_count  integer       NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL,
    updated_at         timestamptz   NOT NULL,
    published_at       timestamptz,
    version            bigint        NOT NULL DEFAULT 0,
    search_vector      tsvector GENERATED ALWAYS AS (
                           setweight(to_tsvector('english', coalesce(title, '')), 'A') ||
                           setweight(to_tsvector('english', coalesce(summary, '')), 'B') ||
                           setweight(to_tsvector('english', coalesce(content, '')), 'C')
                       ) STORED,
    CONSTRAINT ck_kb_articles_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT ck_kb_articles_audience CHECK (audience IN ('ALL', 'STAFF'))
);
CREATE INDEX ix_kb_articles_status ON knowledge_articles (status, published_at DESC);
CREATE INDEX ix_kb_articles_author ON knowledge_articles (author_id);
CREATE INDEX ix_kb_articles_category ON knowledge_articles (category_id);
CREATE INDEX ix_kb_articles_search ON knowledge_articles USING gin (search_vector);

CREATE TABLE kb_article_tags (
    article_id  uuid        NOT NULL REFERENCES knowledge_articles (id) ON DELETE CASCADE,
    tag         varchar(30) NOT NULL,
    PRIMARY KEY (article_id, tag)
);
CREATE INDEX ix_kb_article_tags_tag ON kb_article_tags (tag);

CREATE TABLE kb_article_revisions (
    id           uuid          PRIMARY KEY,
    article_id   uuid          NOT NULL REFERENCES knowledge_articles (id) ON DELETE CASCADE,
    version      integer       NOT NULL,
    title        varchar(200)  NOT NULL,
    summary      varchar(500)  NOT NULL,
    content      text          NOT NULL,
    change_note  varchar(300),
    editor_id    uuid          NOT NULL REFERENCES users (id),
    created_at   timestamptz   NOT NULL,
    CONSTRAINT ux_kb_revisions_version UNIQUE (article_id, version)
);

CREATE TABLE kb_feedback (
    article_id  uuid         NOT NULL REFERENCES knowledge_articles (id) ON DELETE CASCADE,
    user_id     uuid         NOT NULL REFERENCES users (id),
    helpful     boolean      NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    PRIMARY KEY (article_id, user_id)
);

-- -------------------------------------------------------------------------------------
-- Notifications
-- -------------------------------------------------------------------------------------
CREATE TABLE notifications (
    id            uuid          PRIMARY KEY,
    user_id       uuid          NOT NULL REFERENCES users (id),
    type          varchar(30)   NOT NULL,
    title         varchar(200)  NOT NULL,
    body          varchar(500)  NOT NULL,
    ticket_id     uuid          REFERENCES tickets (id),
    -- Identifies the *cause* of the notification. UNIQUE (user_id, dedupe_key) is what stops a retried
    -- request or a repeated scheduler run from notifying the same person twice about the same thing.
    dedupe_key    varchar(160)  NOT NULL,
    email_status  varchar(12)   NOT NULL DEFAULT 'NONE',      -- NONE | SENT | LOG_ONLY | FAILED
    read_at       timestamptz,
    created_at    timestamptz   NOT NULL,
    CONSTRAINT ux_notifications_dedupe UNIQUE (user_id, dedupe_key),
    CONSTRAINT ck_notifications_email CHECK (email_status IN ('NONE', 'SENT', 'LOG_ONLY', 'FAILED'))
);
CREATE INDEX ix_notifications_user_created ON notifications (user_id, created_at DESC);
CREATE INDEX ix_notifications_user_unread ON notifications (user_id) WHERE read_at IS NULL;

CREATE TABLE notification_settings (
    event_type      varchar(30)  PRIMARY KEY,
    in_app_enabled  boolean      NOT NULL DEFAULT true,
    email_enabled   boolean      NOT NULL DEFAULT false,
    updated_at      timestamptz  NOT NULL DEFAULT now()
);

-- -------------------------------------------------------------------------------------
-- AI usage metadata (no prompts, no responses, no ticket content)
-- -------------------------------------------------------------------------------------
CREATE TABLE ai_usage (
    id              uuid         PRIMARY KEY,
    user_id         uuid         NOT NULL REFERENCES users (id),
    feature         varchar(30)  NOT NULL,
    provider        varchar(40),
    model           varchar(100),
    outcome         varchar(24)  NOT NULL,
    error_code      varchar(60),
    latency_ms      integer,
    prompt_chars    integer,
    response_chars  integer,
    input_tokens    integer,
    output_tokens   integer,
    created_at      timestamptz  NOT NULL,
    CONSTRAINT ck_ai_usage_outcome CHECK (outcome IN ('SUCCESS', 'PROVIDER_ERROR', 'INVALID_OUTPUT', 'RATE_LIMITED', 'UNAVAILABLE'))
);
CREATE INDEX ix_ai_usage_user_created ON ai_usage (user_id, created_at DESC);
CREATE INDEX ix_ai_usage_created ON ai_usage (created_at DESC);

-- -------------------------------------------------------------------------------------
-- Audit trail (append-only) — kept apart from application debug logs on purpose
-- -------------------------------------------------------------------------------------
CREATE TABLE audit_events (
    id              uuid          PRIMARY KEY,
    occurred_at     timestamptz   NOT NULL,
    actor_id        uuid          REFERENCES users (id),
    actor_email     varchar(254),                                  -- snapshot at the time of the action
    action          varchar(60)   NOT NULL,
    entity_type     varchar(40)   NOT NULL,
    entity_id       varchar(64),
    summary         varchar(500)  NOT NULL,
    details         text          NOT NULL DEFAULT '{}',
    correlation_id  varchar(64),
    client_ip       varchar(45)
);
CREATE INDEX ix_audit_occurred ON audit_events (occurred_at DESC);
CREATE INDEX ix_audit_actor ON audit_events (actor_id, occurred_at DESC);
CREATE INDEX ix_audit_entity ON audit_events (entity_type, entity_id);
CREATE INDEX ix_audit_action ON audit_events (action, occurred_at DESC);

-- -------------------------------------------------------------------------------------
-- Application settings, idempotency keys, scheduler bookkeeping
-- -------------------------------------------------------------------------------------
CREATE TABLE app_settings (
    setting_key  varchar(80)   PRIMARY KEY,
    setting_value varchar(500) NOT NULL,
    updated_at   timestamptz   NOT NULL DEFAULT now(),
    updated_by   uuid          REFERENCES users (id)
);

-- A repeated POST carrying the same Idempotency-Key returns the originally created resource.
CREATE TABLE idempotency_keys (
    id               uuid         PRIMARY KEY,
    user_id          uuid         NOT NULL REFERENCES users (id),
    idempotency_key  varchar(80)  NOT NULL,
    operation        varchar(40)  NOT NULL,
    resource_id      uuid         NOT NULL,
    created_at       timestamptz  NOT NULL,
    CONSTRAINT ux_idempotency UNIQUE (user_id, operation, idempotency_key)
);
CREATE INDEX ix_idempotency_created ON idempotency_keys (created_at);

CREATE TABLE scheduler_state (
    job_name         varchar(40)  PRIMARY KEY,
    last_run_at      timestamptz,
    last_success_at  timestamptz,
    last_error       varchar(300)
);

-- -------------------------------------------------------------------------------------
-- Append-only guarantee for history tables
-- -------------------------------------------------------------------------------------
CREATE FUNCTION forbid_history_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Rows of % are append-only; % is not allowed', TG_TABLE_NAME, TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER trg_ticket_events_append_only
    BEFORE UPDATE OR DELETE ON ticket_events
    FOR EACH ROW EXECUTE FUNCTION forbid_history_mutation();

CREATE TRIGGER trg_ticket_comments_append_only
    BEFORE UPDATE OR DELETE ON ticket_comments
    FOR EACH ROW EXECUTE FUNCTION forbid_history_mutation();

CREATE TRIGGER trg_audit_events_append_only
    BEFORE UPDATE OR DELETE ON audit_events
    FOR EACH ROW EXECUTE FUNCTION forbid_history_mutation();

-- -------------------------------------------------------------------------------------
-- HTTP sessions (Spring Session JDBC) — keeps the application servers stateless.
-- Verbatim from spring-session-jdbc 4.1.1 (schema-postgresql.sql).
-- -------------------------------------------------------------------------------------
CREATE TABLE SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID)
);

CREATE UNIQUE INDEX SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);

CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BYTEA NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES SPRING_SESSION(PRIMARY_ID) ON DELETE CASCADE
);
