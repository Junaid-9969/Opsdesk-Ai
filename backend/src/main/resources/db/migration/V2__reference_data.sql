-- =====================================================================================
-- OpsDesk AI — reference data that every installation needs (safe for production)
--
-- This is configuration, not demo content, and it contains no users and no credentials:
--   * one default support team and one catch-all category, so a brand-new installation can accept tickets
--   * a business-hours calendar (UTC; an administrator should set the real time zone and hours)
--   * eight DEMONSTRATION SLA policies (4 priorities x 2 ticket types). The targets are examples that
--     an administrator is expected to review; they are not industry standards.
--   * notification and application settings with conservative defaults
-- Demo users, teams and tickets are created by the development-only seeder, never by migrations.
-- =====================================================================================

INSERT INTO teams (id, name, description, active)
VALUES ('10000000-0000-4000-8000-000000000001', 'Service Desk',
        'First-line support. Receives every ticket that has no more specific team.', true);

INSERT INTO ticket_categories (id, name, description, ticket_type, default_team_id, active, sort_order)
VALUES ('30000000-0000-4000-8000-000000000001', 'General',
        'Anything that does not fit another category.', NULL,
        '10000000-0000-4000-8000-000000000001', true, 1000);

INSERT INTO business_calendars (id, name, timezone, start_time, end_time)
VALUES ('20000000-0000-4000-8000-000000000001', 'Standard business hours', 'UTC', '09:00', '17:00');

INSERT INTO business_calendar_days (calendar_id, iso_weekday)
SELECT '20000000-0000-4000-8000-000000000001', d FROM generate_series(1, 5) AS d;

-- Demonstration SLA policies. Minutes are *business* minutes when a calendar is set, wall-clock minutes otherwise.
-- With the 8-hour calendar above: 480 min = 1 business day, 960 = 2 days, 2400 = 5 days.
INSERT INTO sla_policies
    (id, name, ticket_type, priority, business_calendar_id, first_response_minutes, resolution_minutes, escalation_threshold_percent, active)
VALUES
    ('40000000-0000-4000-8000-000000000001', 'Incident / Critical (24x7)', 'INCIDENT',         'CRITICAL', NULL,                                   15,  240, 75, true),
    ('40000000-0000-4000-8000-000000000002', 'Incident / High',            'INCIDENT',         'HIGH',     '20000000-0000-4000-8000-000000000001',  30,  480, 80, true),
    ('40000000-0000-4000-8000-000000000003', 'Incident / Medium',          'INCIDENT',         'MEDIUM',   '20000000-0000-4000-8000-000000000001', 120,  960, 80, true),
    ('40000000-0000-4000-8000-000000000004', 'Incident / Low',             'INCIDENT',         'LOW',      '20000000-0000-4000-8000-000000000001', 240, 1920, 80, true),
    ('40000000-0000-4000-8000-000000000005', 'Request / Critical',         'SERVICE_REQUEST',  'CRITICAL', '20000000-0000-4000-8000-000000000001',  60,  480, 80, true),
    ('40000000-0000-4000-8000-000000000006', 'Request / High',             'SERVICE_REQUEST',  'HIGH',     '20000000-0000-4000-8000-000000000001', 120,  960, 80, true),
    ('40000000-0000-4000-8000-000000000007', 'Request / Medium',           'SERVICE_REQUEST',  'MEDIUM',   '20000000-0000-4000-8000-000000000001', 240, 2400, 80, true),
    ('40000000-0000-4000-8000-000000000008', 'Request / Low',              'SERVICE_REQUEST',  'LOW',      '20000000-0000-4000-8000-000000000001', 480, 4800, 80, true);

-- One row per notification event type. Email is only attempted when SMTP is configured; otherwise
-- the application records email_status = LOG_ONLY instead of pretending a message was sent.
INSERT INTO notification_settings (event_type, in_app_enabled, email_enabled) VALUES
    ('TICKET_CREATED',    true, false),
    ('TICKET_ASSIGNED',   true, true),
    ('TICKET_REASSIGNED', true, true),
    ('COMMENT_ADDED',     true, false),
    ('AGENT_RESPONSE',    true, true),
    ('STATUS_CHANGED',    true, false),
    ('SLA_WARNING',       true, false),
    ('SLA_BREACHED',      true, true),
    ('TICKET_RESOLVED',   true, true),
    ('TICKET_REOPENED',   true, false);

-- Application settings. Types, ranges and descriptions are defined in code (SettingDefinition);
-- the database stores only the current values.
INSERT INTO app_settings (setting_key, setting_value) VALUES
    ('workflow.reopen_window_days',      '7'),     -- how long after resolution a requester may reopen
    ('workflow.auto_close_after_days',   '5'),     -- RESOLVED tickets close automatically after N days (0 = never)
    ('ai.enabled',                       'true'),
    ('ai.model',                         ''),      -- empty = use OPSDESK_AI_MODEL
    ('ai.feature.triage',                'true'),
    ('ai.feature.kb_recommendations',    'true'),
    ('ai.feature.summary',               'true'),
    ('ai.feature.suggest_reply',         'true'),
    ('ai.feature.nl_search',             'true'),
    ('ai.feature.insights',              'true'),
    ('ai.limit.per_minute',              '10'),
    ('ai.limit.per_day',                 '100');

INSERT INTO scheduler_state (job_name) VALUES ('sla-check'), ('auto-close'), ('housekeeping');
