CREATE TABLE deployment_outbox (
    deployment_id BIGINT PRIMARY KEY REFERENCES deployments(id) ON DELETE CASCADE,
    created_at TIMESTAMP NOT NULL,
    processed_at TIMESTAMP,
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(500)
);

ALTER TABLE deployments ADD COLUMN recovery_message VARCHAR(500);

CREATE INDEX idx_deployment_outbox_pending
    ON deployment_outbox (deployment_id) WHERE processed_at IS NULL;

INSERT INTO deployment_outbox (deployment_id, created_at, processed_at, attempts)
SELECT id, started_at, NULL, 0 FROM deployments WHERE status = 'QUEUED';
