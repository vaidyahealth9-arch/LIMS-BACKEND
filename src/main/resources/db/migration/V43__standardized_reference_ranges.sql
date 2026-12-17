-- Standardized Reference Range Types, Multi-Tier JSON, Clinical Phases, and Org Overrides
ALTER TABLE reference_ranges
    ADD COLUMN IF NOT EXISTS organization_id INTEGER REFERENCES organizations(id) ON DELETE CASCADE,
    ADD COLUMN IF NOT EXISTS range_type VARCHAR(30) NOT NULL DEFAULT 'NUMERIC_RANGE',
    ADD COLUMN IF NOT EXISTS condition_label VARCHAR(100),
    ADD COLUMN IF NOT EXISTS tiers_json TEXT,
    ADD COLUMN IF NOT EXISTS titer_threshold INTEGER,
    ADD COLUMN IF NOT EXISTS expected_text VARCHAR(255);

CREATE INDEX IF NOT EXISTS idx_ref_ranges_analyte_org
    ON reference_ranges (analyte_id, organization_id);

-- Optional clinical phase/condition captured on an observation (e.g. Follicular, 1st Trimester, Fasting)
ALTER TABLE observations
    ADD COLUMN IF NOT EXISTS clinical_phase VARCHAR(100);
