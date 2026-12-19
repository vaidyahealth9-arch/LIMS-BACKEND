-- Transactional outbox table for future real-time LIMS -> PHR notifications.
-- Feature-flagged OFF by default (phr.outbox.enabled=false).
CREATE TABLE IF NOT EXISTS phr_outbox_events (
    id              BIGSERIAL PRIMARY KEY,
    organization_id INTEGER      NOT NULL,
    event_type      VARCHAR(100) NOT NULL,
    aggregate_id    VARCHAR(100) NOT NULL,
    payload_json    TEXT         NOT NULL,
    status          VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    retry_count     INTEGER      NOT NULL DEFAULT 0,
    next_retry_at   TIMESTAMPTZ,
    last_error      TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_phr_outbox_dispatch
    ON phr_outbox_events (status, next_retry_at, created_at);

CREATE INDEX IF NOT EXISTS idx_phr_outbox_org
    ON phr_outbox_events (organization_id);
