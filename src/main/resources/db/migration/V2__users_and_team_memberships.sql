-- Owner accounts become general user accounts; team roles move to memberships.
ALTER TABLE owner_accounts RENAME TO users;
ALTER INDEX uq_owner_accounts_active_email RENAME TO uq_users_active_email;
ALTER TABLE users DROP COLUMN role;
ALTER TABLE users ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE team_memberships (
    id UUID PRIMARY KEY,
    team_id UUID NOT NULL REFERENCES teams (id),
    user_id UUID NOT NULL REFERENCES users (id),
    role VARCHAR(32) NOT NULL CHECK (role IN ('OWNER', 'RESPONDER')),
    created_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_team_memberships_active_member
    ON team_memberships (team_id, user_id)
    WHERE deleted_at IS NULL;

CREATE UNIQUE INDEX uq_team_memberships_single_owner
    ON team_memberships (team_id)
    WHERE deleted_at IS NULL AND role = 'OWNER';

CREATE INDEX ix_team_memberships_user ON team_memberships (user_id) WHERE deleted_at IS NULL;

INSERT INTO team_memberships (id, team_id, user_id, role, created_at)
SELECT gen_random_uuid(), t.id, t.owner_id, 'OWNER', t.created_at FROM teams t;

ALTER TABLE teams DROP COLUMN owner_id;
