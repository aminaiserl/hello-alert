-- Team-owned services. Archiving is a soft delete (deleted_at); names are unique among active services.
CREATE TABLE services (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    team_id UUID NOT NULL REFERENCES teams (id),
    runbook_url VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_services_active_name
    ON services (LOWER(name))
    WHERE deleted_at IS NULL;

CREATE INDEX ix_services_team ON services (team_id) WHERE deleted_at IS NULL;
