-- Structured clinical context for organization-level test & analyte interpretation rules
ALTER TABLE organization_test_interpretation_rules
    ADD COLUMN IF NOT EXISTS clinical_context TEXT;

ALTER TABLE organization_analyte_interpretation_rules
    ADD COLUMN IF NOT EXISTS clinical_context TEXT;

-- Tenant-scoped quick preset remarks for lab technicians & pathologists
CREATE TABLE IF NOT EXISTS organization_remark_presets (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    category VARCHAR(50) NOT NULL DEFAULT 'CLINICAL',
    label VARCHAR(100) NOT NULL,
    remark_text TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_org_remark_presets_org
    ON organization_remark_presets (organization_id, is_active);

-- Per-panel (test-level) manual pathologist/lab remarks on a ServiceRequest
CREATE TABLE IF NOT EXISTS service_request_test_remarks (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    service_request_id INTEGER NOT NULL REFERENCES service_requests(id) ON DELETE CASCADE,
    test_id INTEGER NOT NULL REFERENCES tests(id) ON DELETE CASCADE,
    remark_text TEXT NOT NULL,
    author_name VARCHAR(150),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_sr_test_remark UNIQUE (service_request_id, test_id)
);

CREATE INDEX IF NOT EXISTS idx_sr_test_remarks_sr
    ON service_request_test_remarks (service_request_id, organization_id);
