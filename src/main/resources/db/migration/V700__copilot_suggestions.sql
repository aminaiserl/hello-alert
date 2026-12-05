-- Copilot: suggestion sets for an incident and their checked steps with the engineer's outcome.
-- Playbook ids are not foreign keys: playbooks may be edited or archived, the history keeps what was shown.

CREATE TABLE copilot_suggestion_sets (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    team_id UUID NOT NULL REFERENCES teams (id),
    mode VARCHAR(20) NOT NULL CHECK (mode IN ('AI', 'FALLBACK')),
    fallback_reason VARCHAR(40),
    model_id VARCHAR(200),
    created_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    seq BIGINT GENERATED ALWAYS AS IDENTITY
);

CREATE INDEX ix_copilot_sets_incident ON copilot_suggestion_sets (incident_id, created_at DESC, seq DESC);

CREATE TABLE copilot_steps (
    id UUID PRIMARY KEY,
    set_id UUID NOT NULL REFERENCES copilot_suggestion_sets (id),
    position INT NOT NULL,
    playbook_id UUID NOT NULL,
    playbook_title TEXT NOT NULL,
    section_id VARCHAR(100) NOT NULL,
    section_heading TEXT NOT NULL,
    command_id VARCHAR(100),
    language VARCHAR(100),
    command TEXT,
    placeholder_values JSONB NOT NULL DEFAULT '{}',
    unfilled_placeholders JSONB NOT NULL DEFAULT '[]',
    rationale TEXT NOT NULL,
    confidence VARCHAR(10) NOT NULL CHECK (confidence IN ('LOW', 'MEDIUM', 'HIGH')),
    expected_outcome TEXT,
    unknowns JSONB NOT NULL DEFAULT '[]',
    outcome VARCHAR(10) CHECK (outcome IN ('RAN', 'FAILED', 'SKIPPED')),
    outcome_note TEXT,
    outcome_output TEXT,
    outcome_by UUID REFERENCES users (id),
    outcome_at TIMESTAMPTZ,
    UNIQUE (set_id, position)
);
