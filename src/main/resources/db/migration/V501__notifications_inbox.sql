-- In-app notifications: one row per recipient. Read state is per row.
CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    -- Orders notifications created at the same instant (newest insert first).
    seq BIGINT GENERATED ALWAYS AS IDENTITY,
    user_id UUID NOT NULL REFERENCES users (id),
    type VARCHAR(40) NOT NULL,
    title VARCHAR(300) NOT NULL,
    alert_id UUID,
    incident_id UUID,
    created_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ
);

CREATE INDEX ix_notifications_user ON notifications (user_id, created_at DESC, seq DESC);
CREATE INDEX ix_notifications_unread ON notifications (user_id) WHERE read_at IS NULL;
