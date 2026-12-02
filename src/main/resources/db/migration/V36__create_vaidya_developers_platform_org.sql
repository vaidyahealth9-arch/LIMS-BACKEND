-- Create dedicated internal platform organization for SUPER_ADMIN accounts
INSERT INTO organizations (
    organization_name,
    org_type,
    local_identifier_system,
    local_identifier_value,
    country,
    is_collection_centre,
    is_active,
    created_at,
    updated_at
)
VALUES (
    'Vaidya Developers',
    'platform',
    'http://com.lims/organization-id',
    'VAIDYA-DEV',
    'IND',
    FALSE,
    TRUE,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
)
ON CONFLICT (local_identifier_value) DO NOTHING;

-- Reassign all SUPER_ADMIN users to the Vaidya Developers platform organization
UPDATE lims_user
SET organization_id = (
        SELECT id FROM organizations WHERE local_identifier_value = 'VAIDYA-DEV' LIMIT 1
    ),
    updated_at = CURRENT_TIMESTAMP
WHERE id IN (
    SELECT user_id
    FROM lims_user_roles
    WHERE UPPER(role) = 'SUPER_ADMIN'
);
