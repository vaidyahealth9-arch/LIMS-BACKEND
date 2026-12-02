-- =============================================================================
-- V1__init.sql
-- Consolidated LIMS PostgreSQL Schema + Global Subscription Plans
-- Matches all JPA entities in com.halo.lims.model.*
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Core Tenant & Branding
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS organizations (
    id SERIAL PRIMARY KEY,
    organization_name VARCHAR(255) NOT NULL,
    org_type VARCHAR(100) NOT NULL,
    contact_phone VARCHAR(50),
    contact_email VARCHAR(100),
    address_line1 VARCHAR(255),
    address_line2 VARCHAR(255),
    city VARCHAR(100),
    state VARCHAR(100),
    postal_code VARCHAR(20),
    country VARCHAR(100),
    abdm_facility_id VARCHAR(255),
    gstin VARCHAR(15),
    local_identifier_system VARCHAR(255) NOT NULL,
    local_identifier_value VARCHAR(255) NOT NULL UNIQUE,
    report_header_image TEXT,
    report_footer_image TEXT,
    header_image_asset_id INTEGER,
    footer_image_asset_id INTEGER,
    report_header_margin_mm INTEGER,
    report_footer_margin_mm INTEGER,
    report_header_height_mm INTEGER,
    report_footer_height_mm INTEGER,
    parent_organization_id INTEGER REFERENCES organizations(id),
    is_collection_centre BOOLEAN DEFAULT FALSE,
    b2b_discount_percent DECIMAL(5, 2) DEFAULT 0.00,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS media_assets (
    id SERIAL PRIMARY KEY,
    file_name VARCHAR(255) NOT NULL,
    asset_type VARCHAR(100),
    entity_type VARCHAR(50),
    entity_id INTEGER,
    storage_provider VARCHAR(20),
    storage_path VARCHAR(1024),
    public_url VARCHAR(1024),
    file_size_bytes INTEGER,
    checksum_sha256 VARCHAR(64),
    width_px INTEGER,
    height_px INTEGER,
    url TEXT NOT NULL,
    mime_type VARCHAR(100),
    file_size BIGINT,
    uploaded_by INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- -----------------------------------------------------------------------------
-- 2. Practitioners, Users & Roles
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS practitioners (
    id SERIAL PRIMARY KEY,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100),
    middle_name VARCHAR(100),
    prefix VARCHAR(20),
    gender VARCHAR(10),
    date_of_birth DATE,
    contact_phone VARCHAR(50),
    contact_email VARCHAR(100),
    mci_reg_no VARCHAR(100),
    mci_reg_system VARCHAR(255),
    signature_image TEXT,
    signature_image_asset_id INTEGER,
    local_identifier_system VARCHAR(255) NOT NULL,
    local_identifier_value VARCHAR(255) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS lims_user (
    id SERIAL PRIMARY KEY,
    username VARCHAR(100) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    practitioner_id INTEGER UNIQUE REFERENCES practitioners(id),
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS lims_user_roles (
    user_id INTEGER NOT NULL REFERENCES lims_user(id) ON DELETE CASCADE,
    role VARCHAR(255),
    PRIMARY KEY (user_id, role)
);

-- -----------------------------------------------------------------------------
-- 3. Subscriptions & Billing Entitlements
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS subscription_plans (
    id SERIAL PRIMARY KEY,
    plan_name VARCHAR(100) NOT NULL,
    price DECIMAL(10, 2) NOT NULL,
    discounted_price DECIMAL(10, 2) NOT NULL,
    discount_percentage INTEGER NOT NULL,
    trial_days INTEGER NOT NULL DEFAULT 7,
    razorpay_plan_id VARCHAR(255),
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    billing_cycle VARCHAR(50),
    billing_months INTEGER NOT NULL DEFAULT 1,
    max_users INTEGER,
    max_tests_per_month INTEGER,
    max_reports INTEGER,
    includes_advanced_analytics BOOLEAN DEFAULT FALSE,
    includes_custom_branding BOOLEAN DEFAULT FALSE,
    includes_api_access BOOLEAN DEFAULT FALSE,
    includes_priority_support BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_subscription_plans_plan_name ON subscription_plans(plan_name);

CREATE TABLE IF NOT EXISTS subscriptions (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE REFERENCES organizations(id) ON DELETE CASCADE,
    plan_id INTEGER NOT NULL REFERENCES subscription_plans(id),
    subscription_status VARCHAR(50) NOT NULL DEFAULT 'TRIAL',
    current_cycle_start TIMESTAMPTZ,
    current_cycle_end TIMESTAMPTZ,
    trial_end_date TIMESTAMPTZ,
    razorpay_subscription_id VARCHAR(255) UNIQUE,
    razorpay_customer_id VARCHAR(255),
    monthly_amount DECIMAL(10, 2) NOT NULL,
    discounted_amount DECIMAL(10, 2) NOT NULL,
    payment_method VARCHAR(50),
    auto_renewal BOOLEAN NOT NULL DEFAULT TRUE,
    renewal_attempts INTEGER DEFAULT 0,
    cancellation_reason TEXT,
    cancelled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_subscriptions_organization_id ON subscriptions(organization_id);
CREATE INDEX IF NOT EXISTS idx_subscriptions_status ON subscriptions(subscription_status);
CREATE INDEX IF NOT EXISTS idx_subscriptions_razorpay_subscription_id ON subscriptions(razorpay_subscription_id);
CREATE INDEX IF NOT EXISTS idx_subscriptions_razorpay_customer_id ON subscriptions(razorpay_customer_id);

CREATE TABLE IF NOT EXISTS subscription_payments (
    id SERIAL PRIMARY KEY,
    subscription_id INTEGER NOT NULL REFERENCES subscriptions(id) ON DELETE CASCADE,
    razorpay_payment_id VARCHAR(255) UNIQUE,
    razorpay_invoice_id VARCHAR(255),
    payment_status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    amount DECIMAL(10, 2) NOT NULL,
    transaction_fee DECIMAL(10, 2),
    net_amount DECIMAL(10, 2),
    currency VARCHAR(10) DEFAULT 'INR',
    payment_date TIMESTAMPTZ,
    cycle_start TIMESTAMPTZ,
    cycle_end TIMESTAMPTZ,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_subscription_payments_subscription_id ON subscription_payments(subscription_id);
CREATE INDEX IF NOT EXISTS idx_subscription_payments_status ON subscription_payments(payment_status);
CREATE INDEX IF NOT EXISTS idx_subscription_payments_razorpay_payment_id ON subscription_payments(razorpay_payment_id);
CREATE INDEX IF NOT EXISTS idx_subscription_payments_created_at ON subscription_payments(created_at);

-- -----------------------------------------------------------------------------
-- 4. Master & Organization-Scoped Test Catalog
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS specimen_types (
    id SERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    snomed_code VARCHAR(50),
    snomed_system VARCHAR(255),
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS units (
    id SERIAL PRIMARY KEY,
    name VARCHAR(50) NOT NULL,
    ucum_code VARCHAR(50) UNIQUE,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tests (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER REFERENCES organizations(id),
    test_name VARCHAR(255) NOT NULL,
    local_code VARCHAR(100) NOT NULL UNIQUE,
    loinc_code VARCHAR(50) UNIQUE,
    loinc_system VARCHAR(255),
    department VARCHAR(100),
    container_description TEXT,
    method VARCHAR(255),
    measuring_principle TEXT,
    turn_around_time_text VARCHAR(255),
    reflex_profile_text TEXT,
    report_notes TEXT,
    default_price DECIMAL(10, 2) DEFAULT 0.00,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS test_analytes (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER REFERENCES organizations(id),
    analyte_code VARCHAR(100) NOT NULL UNIQUE,
    analyte_name VARCHAR(255) NOT NULL,
    parent_test_id INTEGER NOT NULL REFERENCES tests(id),
    loinc_code VARCHAR(50) UNIQUE,
    loinc_system VARCHAR(255),
    unit_id INTEGER REFERENCES units(id),
    result_type VARCHAR(50) NOT NULL,
    decimal_places INTEGER,
    biological_ref_interval TEXT,
    is_derived BOOLEAN NOT NULL DEFAULT FALSE,
    formula TEXT,
    method VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS reference_ranges (
    id SERIAL PRIMARY KEY,
    analyte_id INTEGER NOT NULL REFERENCES test_analytes(id),
    gender VARCHAR(10),
    min_age_years INTEGER,
    max_age_years INTEGER,
    min_age_days INTEGER,
    max_age_days INTEGER,
    low_value DECIMAL(10, 4),
    high_value DECIMAL(10, 4),
    critical_low DECIMAL(10, 4),
    critical_high DECIMAL(10, 4),
    text_range VARCHAR(255),
    interpretation_code VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS test_interpretation_rules (
    id SERIAL PRIMARY KEY,
    rule_id VARCHAR(100) NOT NULL UNIQUE,
    analyte_id INTEGER NOT NULL REFERENCES test_analytes(id),
    condition_expression TEXT NOT NULL,
    classification VARCHAR(100),
    auto_comment TEXT,
    reflex_action_text TEXT,
    priority VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS test_panels (
    id SERIAL PRIMARY KEY,
    panel_name VARCHAR(255) NOT NULL,
    local_code VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS panel_tests (
    panel_id INTEGER NOT NULL REFERENCES test_panels(id),
    test_id INTEGER NOT NULL REFERENCES tests(id),
    display_order INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (panel_id, test_id)
);

CREATE TABLE IF NOT EXISTS organization_tests (
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    test_id INTEGER NOT NULL REFERENCES tests(id),
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    price DECIMAL(10, 2),
    specimen_type_id INTEGER REFERENCES specimen_types(id),
    default_number_of_specimens INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (organization_id, test_id)
);

CREATE TABLE IF NOT EXISTS organization_test_analytes (
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    test_analyte_id INTEGER NOT NULL REFERENCES test_analytes(id),
    result_type VARCHAR(50),
    decimal_places INTEGER,
    biological_ref_interval TEXT,
    code VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (organization_id, test_analyte_id)
);

CREATE TABLE IF NOT EXISTS organization_test_interpretation_rules (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER,
    test_id INTEGER,
    condition_expression TEXT NOT NULL,
    classification VARCHAR(100),
    auto_comment TEXT,
    reflex_action_text TEXT,
    priority VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (organization_id, test_id) REFERENCES organization_tests(organization_id, test_id)
);

CREATE TABLE IF NOT EXISTS organization_analyte_interpretation_rules (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    analyte_id INTEGER NOT NULL REFERENCES test_analytes(id),
    condition_expression TEXT NOT NULL,
    classification VARCHAR(100),
    auto_comment TEXT,
    reflex_action_text TEXT,
    priority VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- -----------------------------------------------------------------------------
-- 5. Packages & Referring Doctors
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_packages (
    id BIGSERIAL PRIMARY KEY,
    organization_id INTEGER REFERENCES organizations(id),
    package_name VARCHAR(255) NOT NULL,
    package_code VARCHAR(100) NOT NULL,
    description TEXT,
    price DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    fasting_required BOOLEAN DEFAULT FALSE,
    tat_hours INTEGER DEFAULT 24,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_test_packages_org ON test_packages(organization_id);
CREATE INDEX IF NOT EXISTS idx_test_packages_code ON test_packages(package_code);

CREATE TABLE IF NOT EXISTS package_tests (
    package_id BIGINT NOT NULL REFERENCES test_packages(id) ON DELETE CASCADE,
    test_id INTEGER NOT NULL REFERENCES tests(id) ON DELETE CASCADE,
    display_order INTEGER DEFAULT 0,
    PRIMARY KEY (package_id, test_id)
);

CREATE INDEX IF NOT EXISTS idx_package_tests_pkg ON package_tests(package_id);

CREATE TABLE IF NOT EXISTS referring_doctors (
    id BIGSERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    doctor_name VARCHAR(150) NOT NULL,
    clinic_name VARCHAR(200),
    contact_phone VARCHAR(50),
    contact_email VARCHAR(100),
    mci_reg_no VARCHAR(100),
    commission_percent DECIMAL(5, 2) DEFAULT 0.00,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_ref_doctors_org ON referring_doctors(organization_id);

-- -----------------------------------------------------------------------------
-- 6. Clinical Transactional & Billing Tables
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS patients (
    id SERIAL PRIMARY KEY,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100),
    middle_name VARCHAR(100),
    gender VARCHAR(10) NOT NULL,
    date_of_birth DATE NOT NULL,
    contact_phone VARCHAR(255),
    contact_email VARCHAR(255),
    address_line1 VARCHAR(512),
    address_line2 VARCHAR(512),
    city VARCHAR(100),
    state VARCHAR(100),
    postal_code VARCHAR(20),
    country VARCHAR(100),
    abha_address VARCHAR(255) UNIQUE,
    abha_id VARCHAR(255) UNIQUE,
    abha_id_system VARCHAR(255),
    abdm_link_status VARCHAR(50),
    abdm_status_message TEXT,
    abdm_last_linked_at TIMESTAMPTZ,
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    local_mrn_system VARCHAR(255) NOT NULL,
    local_mrn_value VARCHAR(255) NOT NULL UNIQUE,
    relationship VARCHAR(50),
    is_dependent BOOLEAN DEFAULT FALSE,
    contact_phone_normalized VARCHAR(20),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS encounters (
    id SERIAL PRIMARY KEY,
    patient_id INTEGER NOT NULL REFERENCES patients(id),
    start_time TIMESTAMPTZ NOT NULL,
    end_time TIMESTAMPTZ,
    status VARCHAR(50) NOT NULL,
    encounter_class VARCHAR(100),
    service_provider_id INTEGER REFERENCES organizations(id),
    ref_doctor VARCHAR(100),
    local_encounter_system VARCHAR(255) NOT NULL,
    local_encounter_value VARCHAR(255) NOT NULL UNIQUE,
    approving_practitioner_id INTEGER REFERENCES practitioners(id),
    referring_doctor_id BIGINT REFERENCES referring_doctors(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS service_requests (
    id SERIAL PRIMARY KEY,
    patient_id INTEGER NOT NULL REFERENCES patients(id),
    requester_id INTEGER NOT NULL REFERENCES practitioners(id),
    encounter_id INTEGER REFERENCES encounters(id),
    order_date TIMESTAMPTZ NOT NULL,
    status VARCHAR(50) NOT NULL,
    priority VARCHAR(20),
    local_order_system VARCHAR(255) NOT NULL,
    local_order_value VARCHAR(255) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_service_requests_patient_id ON service_requests(patient_id);
CREATE INDEX IF NOT EXISTS idx_service_requests_encounter_id ON service_requests(encounter_id);

CREATE TABLE IF NOT EXISTS service_request_items (
    service_request_id INTEGER NOT NULL REFERENCES service_requests(id),
    test_id INTEGER NOT NULL REFERENCES tests(id),
    panel_id INTEGER REFERENCES test_panels(id),
    package_id BIGINT REFERENCES test_packages(id),
    status VARCHAR(50),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (service_request_id, test_id)
);

CREATE TABLE IF NOT EXISTS bills (
    id SERIAL PRIMARY KEY,
    invoice_number VARCHAR(255) NOT NULL UNIQUE,
    invoice_date TIMESTAMPTZ NOT NULL,
    due_date TIMESTAMPTZ,
    encounter_id INTEGER NOT NULL REFERENCES encounters(id),
    patient_id INTEGER NOT NULL REFERENCES patients(id),
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    total_amount DECIMAL(10, 2) NOT NULL,
    discount_percentage DECIMAL(5, 2) NOT NULL,
    discount_amount DECIMAL(10, 2) NOT NULL,
    net_amount DECIMAL(10, 2) NOT NULL,
    paid_amount DECIMAL(10, 2) NOT NULL,
    due_amount DECIMAL(10, 2) NOT NULL,
    status VARCHAR(50) NOT NULL,
    payment_method VARCHAR(50),
    payment_date TIMESTAMPTZ,
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_bills_encounter_id ON bills(encounter_id);

CREATE TABLE IF NOT EXISTS bill_line_items (
    id SERIAL PRIMARY KEY,
    bill_id INTEGER NOT NULL REFERENCES bills(id) ON DELETE CASCADE,
    service_request_id INTEGER,
    source_type VARCHAR(20) NOT NULL,
    source_id BIGINT NOT NULL,
    item_name_snapshot VARCHAR(255) NOT NULL,
    unit_price_snapshot DECIMAL(10, 2) NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 1,
    line_total_snapshot DECIMAL(10, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS rate_cards (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL REFERENCES organizations(id),
    card_name VARCHAR(150) NOT NULL,
    card_type VARCHAR(40) NOT NULL DEFAULT 'WALK_IN',
    discount_percentage DECIMAL(5, 2) NOT NULL DEFAULT 0.00,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS specimens (
    id SERIAL PRIMARY KEY,
    service_request_id INTEGER NOT NULL REFERENCES service_requests(id),
    patient_id INTEGER NOT NULL REFERENCES patients(id),
    specimen_type_id INTEGER REFERENCES specimen_types(id),
    collection_date TIMESTAMPTZ NOT NULL,
    received_date TIMESTAMPTZ,
    status VARCHAR(50) NOT NULL,
    container_id VARCHAR(255),
    quantity_value DECIMAL(10, 4),
    quantity_unit_id INTEGER REFERENCES units(id),
    local_specimen_system VARCHAR(255) NOT NULL,
    local_specimen_value VARCHAR(255) NOT NULL UNIQUE,
    barcode TEXT,
    barcode_regenerated_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS observations (
    id SERIAL PRIMARY KEY,
    analyte_id INTEGER NOT NULL REFERENCES test_analytes(id),
    specimen_id INTEGER REFERENCES specimens(id),
    patient_id INTEGER NOT NULL REFERENCES patients(id),
    service_request_id INTEGER NOT NULL REFERENCES service_requests(id),
    effective_date_time TIMESTAMPTZ NOT NULL,
    issued_date_time TIMESTAMPTZ NOT NULL,
    status VARCHAR(50) NOT NULL,
    value_numeric DECIMAL(15, 8),
    value_string TEXT,
    value_code VARCHAR(255),
    value_code_system VARCHAR(255),
    unit_id INTEGER REFERENCES units(id),
    reference_range_id INTEGER REFERENCES reference_ranges(id),
    interpretation_code VARCHAR(50),
    interpretation_system VARCHAR(255),
    comments TEXT,
    performer_id INTEGER REFERENCES practitioners(id),
    local_observation_system VARCHAR(255) NOT NULL,
    local_observation_value VARCHAR(255) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_observations_service_request_id ON observations(service_request_id);
CREATE INDEX IF NOT EXISTS idx_observations_analyte_id ON observations(analyte_id);

CREATE TABLE IF NOT EXISTS diagnostic_reports (
    id SERIAL PRIMARY KEY,
    version INTEGER DEFAULT 0,
    service_request_id INTEGER NOT NULL REFERENCES service_requests(id),
    patient_id INTEGER NOT NULL REFERENCES patients(id),
    encounter_id INTEGER REFERENCES encounters(id),
    status VARCHAR(50) NOT NULL,
    effective_date_time TIMESTAMPTZ NOT NULL,
    issued_date_time TIMESTAMPTZ NOT NULL,
    report_text TEXT,
    presented_form_url VARCHAR(255),
    report_gcs_url VARCHAR(1024),
    local_report_system VARCHAR(255) NOT NULL,
    local_report_value VARCHAR(255) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_diagnostic_reports_service_request_id ON diagnostic_reports(service_request_id);

CREATE TABLE IF NOT EXISTS diagnostic_report_observations (
    diagnostic_report_id INTEGER NOT NULL REFERENCES diagnostic_reports(id),
    observation_id INTEGER NOT NULL REFERENCES observations(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (diagnostic_report_id, observation_id)
);

-- -----------------------------------------------------------------------------
-- 7. Hub-and-Spoke Specimen Transit Manifests
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS transit_manifests (
    id BIGSERIAL PRIMARY KEY,
    manifest_number VARCHAR(100) NOT NULL UNIQUE,
    origin_branch_id INTEGER NOT NULL REFERENCES organizations(id),
    destination_hub_id INTEGER NOT NULL REFERENCES organizations(id),
    courier_name VARCHAR(150),
    tracking_phone VARCHAR(50),
    status VARCHAR(50) NOT NULL DEFAULT 'DISPATCHED',
    total_tubes INTEGER DEFAULT 0,
    notes TEXT,
    dispatched_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    dispatched_by_user_id INTEGER REFERENCES lims_user(id),
    received_at TIMESTAMPTZ,
    received_by_user_id INTEGER REFERENCES lims_user(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_manifest_origin ON transit_manifests(origin_branch_id);
CREATE INDEX IF NOT EXISTS idx_manifest_dest ON transit_manifests(destination_hub_id);
CREATE INDEX IF NOT EXISTS idx_manifest_status ON transit_manifests(status);

CREATE TABLE IF NOT EXISTS manifest_items (
    id BIGSERIAL PRIMARY KEY,
    manifest_id BIGINT NOT NULL REFERENCES transit_manifests(id) ON DELETE CASCADE,
    specimen_id INTEGER REFERENCES specimens(id),
    service_request_id INTEGER REFERENCES service_requests(id),
    barcode VARCHAR(100) NOT NULL,
    tube_type VARCHAR(100),
    status VARCHAR(50) DEFAULT 'IN_TRANSIT',
    rejection_reason TEXT,
    verified_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_manifest_items_manifest ON manifest_items(manifest_id);
CREATE INDEX IF NOT EXISTS idx_manifest_items_barcode ON manifest_items(barcode);

-- -----------------------------------------------------------------------------
-- 8. Thread-Safe Organization-Scoped Identifier Counters
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bill_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS diagnostic_report_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS encounter_value_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS observation_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS patient_mrn_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS practitioner_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS service_request_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

CREATE TABLE IF NOT EXISTS specimen_value_counters (
    id SERIAL PRIMARY KEY,
    organization_id INTEGER NOT NULL UNIQUE,
    next_counter BIGINT NOT NULL
);

-- -----------------------------------------------------------------------------
-- 9. Global Subscription Plans Seed (V20 + V23 + V30)
-- -----------------------------------------------------------------------------
INSERT INTO subscription_plans (
    plan_name, price, discounted_price, discount_percentage, trial_days,
    description, is_active, billing_cycle, billing_months,
    max_users, max_tests_per_month,
    includes_advanced_analytics, includes_custom_branding, includes_api_access, includes_priority_support
) VALUES
    ('Monthly',  1000.00,  1000.00,  0, 7, 'Monthly diagnostic subscription for standalone labs.', TRUE, 'MONTHLY',     1,  NULL, NULL, TRUE, TRUE, TRUE, TRUE),
    ('6 Months', 6000.00,  5500.00,  8, 7, 'Half-yearly plan with satellite collection centre support (Save ₹500).', TRUE, 'HALF_YEARLY', 6,  NULL, NULL, TRUE, TRUE, TRUE, TRUE),
    ('Yearly',   12000.00, 10000.00, 17, 7, 'Full annual access (Pay for 10 months, get 2 months free!).', TRUE, 'YEARLY',      12, NULL, NULL, TRUE, TRUE, TRUE, TRUE)
ON CONFLICT DO NOTHING;
