CREATE TABLE IF NOT EXISTS walkin_queue_entries (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    token_number VARCHAR(20) NOT NULL,
    queue_date DATE NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100),
    gender VARCHAR(10) NOT NULL,
    date_of_birth DATE,
    age_years INTEGER,
    contact_phone VARCHAR(255) NOT NULL,
    relationship VARCHAR(50),
    phr_patient_id VARCHAR(100),
    status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    admitted_patient_id INTEGER REFERENCES patients(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_walkin_queue_org_date_token UNIQUE (organization_id, queue_date, token_number)
);

CREATE INDEX IF NOT EXISTS idx_walkin_queue_org_date_status
    ON walkin_queue_entries (organization_id, queue_date, status);
