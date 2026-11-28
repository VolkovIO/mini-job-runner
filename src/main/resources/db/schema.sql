CREATE TABLE jobs
(
    id         UUID PRIMARY KEY,
    type       VARCHAR(50) NOT NULL,
    payload    JSONB       NOT NULL,
    status     VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    result     TEXT,
    error      TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_jobs_status
        CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED'))
);

CREATE INDEX idx_jobs_pending
    ON jobs (created_at, id) WHERE status = 'PENDING';