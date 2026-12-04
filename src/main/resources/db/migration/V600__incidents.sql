-- Incidents: team-scoped numbers, links to alerts (an alert belongs to at most one incident) and the timeline.
-- Alert ids are not foreign keys: alerts are another module's table (same wave).

CREATE TABLE incident_counters (
    team_id UUID PRIMARY KEY REFERENCES teams (id),
    last_number BIGINT NOT NULL
);

CREATE TABLE incidents (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams (id),
    number BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('OPEN', 'INVESTIGATING', 'RESOLVED', 'CLOSED')),
    severity SMALLINT NOT NULL CHECK (severity BETWEEN 1 AND 3),
    severity_overridden BOOLEAN NOT NULL DEFAULT FALSE,
    commander_id UUID REFERENCES users (id),
    created_by UUID NOT NULL REFERENCES users (id),
    opened_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    closed_at TIMESTAMPTZ,
    seq BIGINT GENERATED ALWAYS AS IDENTITY,
    UNIQUE (team_id, number)
);

CREATE INDEX ix_incidents_team_opened ON incidents (team_id, opened_at DESC);

CREATE TABLE incident_alerts (
    incident_id UUID NOT NULL REFERENCES incidents (id),
    alert_id UUID NOT NULL UNIQUE,
    linked_at TIMESTAMPTZ NOT NULL,
    seq BIGINT GENERATED ALWAYS AS IDENTITY,
    PRIMARY KEY (incident_id, alert_id)
);

-- Actor ids are not foreign keys so that any module may record system or user entries.
CREATE TABLE incident_timeline (
    id UUID PRIMARY KEY,
    sequence BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    type VARCHAR(60) NOT NULL,
    actor_id UUID,
    summary TEXT NOT NULL,
    details JSONB NOT NULL DEFAULT '{}',
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_incident_timeline_incident ON incident_timeline (incident_id, occurred_at, sequence);
