-- Alerts: reported against a service, routed to the service's team at report time.
-- Team and service names are snapshots so history keeps them after reassignment or archiving.
CREATE TABLE alerts (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams (id),
    team_name VARCHAR(200) NOT NULL,
    service_id UUID NOT NULL REFERENCES services (id),
    service_name VARCHAR(100) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    severity SMALLINT NOT NULL CHECK (severity BETWEEN 1 AND 3),
    status VARCHAR(20) NOT NULL CHECK (status IN ('CREATED', 'ACKNOWLEDGED', 'RESOLVED', 'CLOSED')),
    routing_state VARCHAR(20) NOT NULL CHECK (routing_state IN ('ROUTED', 'ESCALATED', 'NEEDS_ATTENTION')),
    reporter_id UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    acknowledged_at TIMESTAMPTZ,
    acknowledged_by UUID REFERENCES users (id),
    resolved_at TIMESTAMPTZ,
    resolved_by UUID REFERENCES users (id),
    closed_at TIMESTAMPTZ,
    closed_by UUID REFERENCES users (id),
    -- Orders alerts reported at the same instant.
    seq BIGINT GENERATED ALWAYS AS IDENTITY
);

CREATE INDEX ix_alerts_team_created ON alerts (team_id, created_at DESC);
CREATE INDEX ix_alerts_reporter ON alerts (reporter_id);

-- Routing and audit history (notifications sent, transitions, severity changes with their reason).
CREATE TABLE alert_events (
    id UUID PRIMARY KEY,
    seq BIGINT GENERATED ALWAYS AS IDENTITY,
    alert_id UUID NOT NULL REFERENCES alerts (id),
    type VARCHAR(30) NOT NULL,
    actor_id UUID REFERENCES users (id),
    occurred_at TIMESTAMPTZ NOT NULL,
    step VARCHAR(20),
    recipient_ids UUID[] NOT NULL DEFAULT '{}',
    from_severity SMALLINT,
    to_severity SMALLINT,
    note TEXT
);

CREATE INDEX ix_alert_events_alert ON alert_events (alert_id, seq);

-- Pending escalation steps, claimed by the poller with FOR UPDATE SKIP LOCKED and deleted once run.
CREATE TABLE alert_escalation_steps (
    id UUID PRIMARY KEY,
    alert_id UUID NOT NULL REFERENCES alerts (id),
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('RETRY', 'OWNER')),
    target_user_id UUID,
    due_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_alert_escalation_steps_due ON alert_escalation_steps (due_at);
CREATE INDEX ix_alert_escalation_steps_alert ON alert_escalation_steps (alert_id);
