-- Add org-scoped unit and method overrides to organization_test_analytes
ALTER TABLE organization_test_analytes
    ADD COLUMN IF NOT EXISTS unit_id INTEGER REFERENCES units(id);

ALTER TABLE organization_test_analytes
    ADD COLUMN IF NOT EXISTS method VARCHAR(255);
