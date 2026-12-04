-- V40: Persistent, multi-tenant, append-only Activity & NABL Audit Trail

CREATE TABLE IF NOT EXISTS activity_log (
    id                 BIGSERIAL PRIMARY KEY,
    organization_id    INTEGER NOT NULL REFERENCES organizations(id),

    -- WHO
    actor_user_id      INTEGER REFERENCES lims_user(id),
    actor_username     VARCHAR(100) NOT NULL,
    actor_role         VARCHAR(64),

    -- WHAT
    module             VARCHAR(40) NOT NULL,
    action_code        VARCHAR(80) NOT NULL,
    summary            VARCHAR(500) NOT NULL,
    severity           VARCHAR(16) NOT NULL DEFAULT 'INFO',

    -- TARGET RECORD
    entity_type        VARCHAR(64) NOT NULL,
    entity_id          VARCHAR(64) NOT NULL,
    entity_display     VARCHAR(150),
    parent_entity_type VARCHAR(64),
    parent_entity_id   VARCHAR(64),

    -- WHAT CHANGED & METADATA
    changes_json       JSONB,
    metadata_json      JSONB,

    -- CONTEXT / WHERE
    ip_address         VARCHAR(45),
    user_agent         VARCHAR(255),
    request_id         VARCHAR(64),

    -- WHEN
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_activity_org_created
    ON activity_log (organization_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_activity_entity
    ON activity_log (organization_id, entity_type, entity_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_activity_parent
    ON activity_log (organization_id, parent_entity_type, parent_entity_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_activity_actor
    ON activity_log (organization_id, actor_user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_activity_action
    ON activity_log (organization_id, module, action_code, created_at DESC);
