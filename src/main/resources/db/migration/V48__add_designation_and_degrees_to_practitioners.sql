-- Add designation and degrees columns for pathologists/doctors on diagnostic reports
ALTER TABLE practitioners
    ADD COLUMN IF NOT EXISTS designation VARCHAR(255);

ALTER TABLE practitioners
    ADD COLUMN IF NOT EXISTS degrees VARCHAR(255);
