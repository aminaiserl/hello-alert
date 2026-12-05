-- Escalation steps run one by one: a failing step is retried with backoff (attempts counts the failures)
-- and given up after a few attempts (failed_at is set; such steps are kept for diagnosis but never run again).
ALTER TABLE alert_escalation_steps
    ADD COLUMN attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN failed_at TIMESTAMPTZ;

DROP INDEX ix_alert_escalation_steps_due;
CREATE INDEX ix_alert_escalation_steps_due ON alert_escalation_steps (due_at) WHERE failed_at IS NULL;
