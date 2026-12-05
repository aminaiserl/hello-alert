-- Postmortems: one per incident. Sections and collected approvals are stored as JSONB documents.
-- `version` counts content changes (approvals are bound to it); `revision` guards every write (optimistic locking).

CREATE TABLE postmortems (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL UNIQUE REFERENCES incidents (id),
    team_id UUID NOT NULL REFERENCES teams (id),
    title VARCHAR(300) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('DRAFT', 'APPROVED')),
    version BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    sections JSONB NOT NULL,
    approvals JSONB NOT NULL DEFAULT '[]',
    sole_approver_reason VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    approved_at TIMESTAMPTZ,
    generated_at TIMESTAMPTZ,
    ai_unavailable BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX ix_postmortems_team_updated ON postmortems (team_id, updated_at DESC);

-- Debounced regeneration requests ("dirty" flags). A row exists while work is pending or running:
-- requested > done means dirty; leased_until marks the run in flight.
CREATE TABLE postmortem_regenerations (
    incident_id UUID PRIMARY KEY REFERENCES incidents (id),
    requested BIGINT NOT NULL,
    done BIGINT NOT NULL DEFAULT 0,
    due_at TIMESTAMPTZ NOT NULL,
    leased_until TIMESTAMPTZ
);

CREATE INDEX ix_postmortem_regenerations_due ON postmortem_regenerations (due_at);
