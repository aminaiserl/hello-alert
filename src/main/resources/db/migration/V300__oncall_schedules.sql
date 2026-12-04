-- On-call: per-team settings, an ordered weekly rotation, and one-off overrides.
-- Shifts are not stored: they are computed from these tables (the calendar is a forecast).

CREATE TABLE oncall_settings (
    team_id UUID PRIMARY KEY REFERENCES teams (id),
    timezone VARCHAR(64) NOT NULL,
    handoff_day VARCHAR(9) NOT NULL
        CHECK (handoff_day IN ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')),
    handoff_time TIME NOT NULL,
    ack_timeout_minutes INTEGER NOT NULL CHECK (ack_timeout_minutes BETWEEN 1 AND 60),
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE oncall_rotations (
    team_id UUID PRIMARY KEY REFERENCES teams (id),
    start_date DATE NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE oncall_rotation_members (
    team_id UUID NOT NULL REFERENCES oncall_rotations (team_id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    user_id UUID NOT NULL REFERENCES users (id),
    PRIMARY KEY (team_id, position),
    UNIQUE (team_id, user_id)
);

CREATE TABLE oncall_overrides (
    id UUID PRIMARY KEY,
    -- Breaks ties between overrides created at the same instant: the later insert wins.
    seq BIGINT GENERATED ALWAYS AS IDENTITY,
    team_id UUID NOT NULL REFERENCES teams (id),
    user_id UUID NOT NULL REFERENCES users (id),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ,
    CHECK (ends_at > starts_at)
);

CREATE INDEX ix_oncall_overrides_team_range ON oncall_overrides (team_id, ends_at) WHERE deleted_at IS NULL;
