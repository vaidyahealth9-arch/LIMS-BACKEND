CREATE TABLE IF NOT EXISTS organization_test_analyte_mappings (
    organization_id INTEGER NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    test_id INTEGER NOT NULL REFERENCES tests(id) ON DELETE CASCADE,
    test_analyte_id INTEGER NOT NULL REFERENCES test_analytes(id) ON DELETE CASCADE,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (organization_id, test_id, test_analyte_id)
);

CREATE INDEX IF NOT EXISTS idx_org_test_analyte_mappings_org_test
    ON organization_test_analyte_mappings (organization_id, test_id);
