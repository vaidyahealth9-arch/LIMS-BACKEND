-- Backfill referring_doctors from existing encounters that only stored ref_doctor as text
INSERT INTO referring_doctors (organization_id, doctor_name, commission_percent, is_active, created_at, updated_at)
SELECT DISTINCT
    COALESCE(e.service_provider_id, p.organization_id) AS organization_id,
    TRIM(e.ref_doctor) AS doctor_name,
    0.00,
    TRUE,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
FROM encounters e
JOIN patients p ON p.id = e.patient_id
WHERE e.referring_doctor_id IS NULL
  AND e.ref_doctor IS NOT NULL
  AND TRIM(e.ref_doctor) <> ''
  AND COALESCE(e.service_provider_id, p.organization_id) IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM referring_doctors rd
      WHERE rd.organization_id = COALESCE(e.service_provider_id, p.organization_id)
        AND LOWER(TRIM(rd.doctor_name)) = LOWER(TRIM(e.ref_doctor))
  );

-- Link existing encounters to their corresponding referring_doctors row
UPDATE encounters e
SET referring_doctor_id = rd.id
FROM patients p, referring_doctors rd
WHERE e.patient_id = p.id
  AND e.referring_doctor_id IS NULL
  AND e.ref_doctor IS NOT NULL
  AND TRIM(e.ref_doctor) <> ''
  AND rd.organization_id = COALESCE(e.service_provider_id, p.organization_id)
  AND LOWER(TRIM(rd.doctor_name)) = LOWER(TRIM(e.ref_doctor));
