-- CreateEnum
CREATE TYPE user_status AS ENUM ('ACTIVE', 'SUSPENDED', 'DEACTIVATED');

-- CreateEnum
CREATE TYPE workspace_type AS ENUM ('PERSONAL', 'HOUSEHOLD', 'BUSINESS', 'SERVICE_PROVIDER');

-- CreateEnum
CREATE TYPE member_role AS ENUM ('OWNER', 'ADMIN', 'MANAGER', 'STAFF', 'MEMBER');

-- CreateEnum
CREATE TYPE invitation_status AS ENUM ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED');

-- CreateEnum
CREATE TYPE token_purpose AS ENUM ('VERIFY_EMAIL', 'RESET_PASSWORD');

-- CreateEnum
CREATE TYPE asset_status AS ENUM ('ACTIVE', 'IN_USE', 'AVAILABLE', 'UNDER_MAINTENANCE', 'UNDER_REPAIR', 'DAMAGED', 'LOST', 'STOLEN', 'SOLD', 'TRANSFERRED', 'DISPOSED');

-- CreateEnum
CREATE TYPE asset_condition AS ENUM ('NEW', 'EXCELLENT', 'GOOD', 'FAIR', 'POOR', 'DAMAGED', 'NON_FUNCTIONAL');

-- CreateEnum
CREATE TYPE document_type AS ENUM ('RECEIPT', 'INVOICE', 'WARRANTY', 'MANUAL', 'SPECIFICATION', 'SERVICE_REPORT', 'INSPECTION_REPORT', 'INSURANCE', 'PHOTO', 'OTHER');

-- CreateEnum
CREATE TYPE warranty_type AS ENUM ('MANUFACTURER', 'RETAILER', 'EXTENDED', 'SERVICE_CONTRACT', 'PARTS', 'LABOUR');

-- CreateEnum
CREATE TYPE schedule_kind AS ENUM ('ONE_TIME', 'DATE_RECURRING', 'USAGE_BASED', 'MANUAL_INSPECTION');

-- CreateEnum
CREATE TYPE maintenance_status AS ENUM ('SCHEDULED', 'COMPLETED', 'MISSED', 'CANCELLED');

-- CreateEnum
CREATE TYPE repair_status AS ENUM ('REPORTED', 'AWAITING_INSPECTION', 'DIAGNOSED', 'AWAITING_APPROVAL', 'IN_PROGRESS', 'AWAITING_PARTS', 'COMPLETED', 'REJECTED', 'CANCELLED');

-- CreateEnum
CREATE TYPE verification_status AS ENUM ('OWNER_REPORTED', 'DOCUMENT_SUPPORTED', 'PROVIDER_SUBMITTED', 'OWNER_APPROVED', 'PROVIDER_IDENTITY_VERIFIED', 'ORGANIZATION_VERIFIED', 'EXTERNALLY_VERIFIED');

-- CreateEnum
CREATE TYPE record_category AS ENUM ('PURCHASE', 'WARRANTY', 'REPAIR', 'MAINTENANCE', 'INSPECTION', 'COMPONENT', 'PHOTO');

-- CreateEnum
CREATE TYPE transfer_status AS ENUM ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED', 'EXPIRED');

-- CreateTable
CREATE TABLE users (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    email TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    email_verified_at TIMESTAMPTZ,
    status user_status NOT NULL DEFAULT 'ACTIVE',
    display_name TEXT NOT NULL,
    language TEXT NOT NULL DEFAULT 'en',
    currency CHAR(3) NOT NULL DEFAULT 'LKR',
    time_zone TEXT NOT NULL DEFAULT 'Asia/Colombo',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT users_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE session (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    refresh_token_hash TEXT NOT NULL,
    previous_token_hash TEXT,
    user_agent TEXT,
    ip_address TEXT,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT session_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE auth_token (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    purpose token_purpose NOT NULL,
    token_hash TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT auth_token_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE workspace (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    name TEXT NOT NULL,
    type workspace_type NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT workspace_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE workspace_member (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role member_role NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT workspace_member_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE workspace_invitation (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL,
    email TEXT NOT NULL,
    role member_role NOT NULL,
    token_hash TEXT NOT NULL,
    status invitation_status NOT NULL DEFAULT 'PENDING',
    invited_by_id UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT workspace_invitation_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset_category (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    workspace_id UUID,
    parent_id UUID,
    name TEXT NOT NULL,

    CONSTRAINT asset_category_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    public_code TEXT NOT NULL,
    workspace_id UUID NOT NULL,
    category_id UUID,
    location_id UUID,
    name TEXT NOT NULL,
    description TEXT,
    brand TEXT,
    manufacturer TEXT,
    model TEXT,
    serial_number TEXT,
    sku TEXT,
    status asset_status NOT NULL DEFAULT 'ACTIVE',
    condition asset_condition,
    custom_fields JSONB,
    tags TEXT[] DEFAULT ARRAY[]::TEXT[],
    version INTEGER NOT NULL DEFAULT 1,
    archived_at TIMESTAMPTZ,
    created_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT asset_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE qr_code (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    token TEXT NOT NULL,
    is_public BOOLEAN NOT NULL DEFAULT false,
    public_fields TEXT[] DEFAULT ARRAY[]::TEXT[],
    expires_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT qr_code_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE purchase (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    purchased_on DATE,
    price DECIMAL(14,2),
    currency CHAR(3),
    vendor TEXT,
    location TEXT,
    invoice_number TEXT,
    payment_ref TEXT,
    notes TEXT,
    created_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT purchase_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE document (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    type document_type NOT NULL,
    title TEXT NOT NULL,
    expires_on DATE,
    deleted_at TIMESTAMPTZ,
    created_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT document_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE document_version (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    document_id UUID NOT NULL,
    version INTEGER NOT NULL,
    storage_key TEXT NOT NULL,
    original_name TEXT NOT NULL,
    mime_type TEXT NOT NULL,
    size_bytes INTEGER NOT NULL,
    sha256 TEXT NOT NULL,
    uploaded_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT document_version_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE warranty (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    component_id UUID,
    name TEXT NOT NULL,
    provider TEXT,
    type warranty_type NOT NULL,
    starts_on DATE,
    ends_on DATE,
    coverage TEXT,
    exclusions TEXT,
    claim_contact TEXT,
    document_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT warranty_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE warranty_claim (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    warranty_id UUID NOT NULL,
    submitted_on DATE NOT NULL,
    reference TEXT,
    reason TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'SUBMITTED',
    notes TEXT,
    resolution TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT warranty_claim_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE maintenance_plan (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    title TEXT NOT NULL,
    kind schedule_kind NOT NULL,
    interval_days INTEGER,
    usage_unit TEXT,
    usage_interval DECIMAL(14,2),
    next_due_on DATE,
    next_due_usage DECIMAL(14,2),
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT maintenance_plan_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE usage_reading (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    unit TEXT NOT NULL,
    value DECIMAL(14,2) NOT NULL,
    read_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT usage_reading_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE maintenance_record (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    plan_id UUID,
    title TEXT NOT NULL,
    description TEXT,
    status maintenance_status NOT NULL DEFAULT 'SCHEDULED',
    scheduled_on DATE,
    completed_at TIMESTAMPTZ,
    assignee_id UUID,
    provider_name TEXT,
    cost DECIMAL(14,2),
    currency CHAR(3),
    parts_used TEXT,
    notes TEXT,
    version INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT maintenance_record_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE repair (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    issue TEXT NOT NULL,
    description TEXT,
    diagnosis TEXT,
    actions TEXT,
    status repair_status NOT NULL DEFAULT 'REPORTED',
    verification verification_status NOT NULL DEFAULT 'OWNER_REPORTED',
    started_on DATE,
    completed_on DATE,
    labour_cost DECIMAL(14,2),
    parts_cost DECIMAL(14,2),
    currency CHAR(3),
    version INTEGER NOT NULL DEFAULT 1,
    created_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT repair_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE service_invitation (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    repair_id UUID NOT NULL,
    provider_email TEXT NOT NULL,
    provider_workspace_id UUID,
    token_hash TEXT NOT NULL,
    status invitation_status NOT NULL DEFAULT 'PENDING',
    shared_fields TEXT[] DEFAULT ARRAY[]::TEXT[],
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT service_invitation_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset_component (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    name TEXT NOT NULL,
    manufacturer TEXT,
    model TEXT,
    serial_number TEXT,
    installed_on DATE,
    removed_on DATE,
    replaces_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT asset_component_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE inspection (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    inspected_at TIMESTAMPTZ NOT NULL,
    inspector_id UUID NOT NULL,
    condition asset_condition NOT NULL,
    checklist JSONB,
    observations TEXT,
    defects TEXT,
    recommendation TEXT,

    CONSTRAINT inspection_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset_event (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    type TEXT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    summary TEXT NOT NULL,
    actor_id UUID,
    source TEXT NOT NULL DEFAULT 'OWNER',
    verification verification_status NOT NULL DEFAULT 'OWNER_REPORTED',
    record_id UUID,
    supersedes_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT asset_event_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE ownership_transfer (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    from_workspace_id UUID NOT NULL,
    to_workspace_id UUID,
    recipient_email TEXT NOT NULL,
    token_hash TEXT NOT NULL,
    status transfer_status NOT NULL DEFAULT 'PENDING',
    shared_categories record_category[] DEFAULT ARRAY[]::record_category[],
    initiated_by_id UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT ownership_transfer_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE ownership_period (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at TIMESTAMPTZ,
    transfer_id UUID,

    CONSTRAINT ownership_period_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset_record_grant (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    source_workspace_id UUID NOT NULL,
    recipient_workspace_id UUID NOT NULL,
    category record_category NOT NULL,
    transfer_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT asset_record_grant_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE location (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL,
    name TEXT NOT NULL,
    address TEXT,

    CONSTRAINT location_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE department (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL,
    name TEXT NOT NULL,

    CONSTRAINT department_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset_assignment (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    member_id UUID,
    department_id UUID,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    returned_at TIMESTAMPTZ,
    assigned_by_id UUID NOT NULL,

    CONSTRAINT asset_assignment_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE asset_movement (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL,
    workspace_id UUID NOT NULL,
    from_location_id UUID,
    to_location_id UUID,
    reason TEXT,
    moved_by_id UUID NOT NULL,
    moved_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT asset_movement_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE notification (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    workspace_id UUID,
    type TEXT NOT NULL,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT notification_pkey PRIMARY KEY (id)
);

-- CreateTable
CREATE TABLE audit_log (
    id UUID NOT NULL DEFAULT gen_random_uuid(),
    action TEXT NOT NULL,
    actor_id UUID,
    workspace_id UUID,
    target_id TEXT,
    ip_address TEXT,
    metadata JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT audit_log_pkey PRIMARY KEY (id)
);

-- CreateIndex
CREATE UNIQUE INDEX users_email_key ON users(email);

-- CreateIndex
CREATE UNIQUE INDEX session_refresh_token_hash_key ON session(refresh_token_hash);

-- CreateIndex
CREATE UNIQUE INDEX session_previous_token_hash_key ON session(previous_token_hash);

-- CreateIndex
CREATE INDEX session_user_id_idx ON session(user_id);

-- CreateIndex
CREATE UNIQUE INDEX auth_token_token_hash_key ON auth_token(token_hash);

-- CreateIndex
CREATE INDEX auth_token_user_id_purpose_idx ON auth_token(user_id, purpose);

-- CreateIndex
CREATE INDEX workspace_member_user_id_idx ON workspace_member(user_id);

-- CreateIndex
CREATE UNIQUE INDEX workspace_member_workspace_id_user_id_key ON workspace_member(workspace_id, user_id);

-- CreateIndex
CREATE UNIQUE INDEX workspace_invitation_token_hash_key ON workspace_invitation(token_hash);

-- CreateIndex
CREATE INDEX workspace_invitation_workspace_id_status_idx ON workspace_invitation(workspace_id, status);

-- CreateIndex
CREATE INDEX workspace_invitation_email_idx ON workspace_invitation(email);

-- CreateIndex
CREATE INDEX asset_category_workspace_id_idx ON asset_category(workspace_id);

-- CreateIndex
CREATE UNIQUE INDEX asset_public_code_key ON asset(public_code);

-- CreateIndex
CREATE INDEX asset_workspace_id_status_idx ON asset(workspace_id, status);

-- CreateIndex
CREATE INDEX asset_workspace_id_name_idx ON asset(workspace_id, name);

-- CreateIndex
CREATE INDEX asset_serial_number_idx ON asset(serial_number);

-- CreateIndex
CREATE UNIQUE INDEX qr_code_token_key ON qr_code(token);

-- CreateIndex
CREATE INDEX qr_code_asset_id_idx ON qr_code(asset_id);

-- CreateIndex
CREATE INDEX purchase_asset_id_idx ON purchase(asset_id);

-- CreateIndex
CREATE INDEX purchase_workspace_id_idx ON purchase(workspace_id);

-- CreateIndex
CREATE INDEX document_asset_id_idx ON document(asset_id);

-- CreateIndex
CREATE INDEX document_workspace_id_idx ON document(workspace_id);

-- CreateIndex
CREATE UNIQUE INDEX document_version_storage_key_key ON document_version(storage_key);

-- CreateIndex
CREATE UNIQUE INDEX document_version_document_id_version_key ON document_version(document_id, version);

-- CreateIndex
CREATE INDEX warranty_asset_id_idx ON warranty(asset_id);

-- CreateIndex
CREATE INDEX warranty_workspace_id_ends_on_idx ON warranty(workspace_id, ends_on);

-- CreateIndex
CREATE INDEX warranty_claim_warranty_id_idx ON warranty_claim(warranty_id);

-- CreateIndex
CREATE INDEX maintenance_plan_workspace_id_next_due_on_idx ON maintenance_plan(workspace_id, next_due_on);

-- CreateIndex
CREATE INDEX usage_reading_asset_id_unit_read_at_idx ON usage_reading(asset_id, unit, read_at);

-- CreateIndex
CREATE INDEX maintenance_record_asset_id_idx ON maintenance_record(asset_id);

-- CreateIndex
CREATE INDEX maintenance_record_workspace_id_status_scheduled_on_idx ON maintenance_record(workspace_id, status, scheduled_on);

-- CreateIndex
CREATE INDEX repair_asset_id_idx ON repair(asset_id);

-- CreateIndex
CREATE INDEX repair_workspace_id_status_idx ON repair(workspace_id, status);

-- CreateIndex
CREATE UNIQUE INDEX service_invitation_token_hash_key ON service_invitation(token_hash);

-- CreateIndex
CREATE INDEX service_invitation_provider_workspace_id_idx ON service_invitation(provider_workspace_id);

-- CreateIndex
CREATE UNIQUE INDEX asset_component_replaces_id_key ON asset_component(replaces_id);

-- CreateIndex
CREATE INDEX asset_component_asset_id_idx ON asset_component(asset_id);

-- CreateIndex
CREATE INDEX inspection_asset_id_inspected_at_idx ON inspection(asset_id, inspected_at);

-- CreateIndex
CREATE INDEX asset_event_asset_id_occurred_at_idx ON asset_event(asset_id, occurred_at);

-- CreateIndex
CREATE UNIQUE INDEX ownership_transfer_token_hash_key ON ownership_transfer(token_hash);

-- CreateIndex
CREATE INDEX ownership_transfer_asset_id_status_idx ON ownership_transfer(asset_id, status);

-- CreateIndex
CREATE INDEX ownership_transfer_recipient_email_idx ON ownership_transfer(recipient_email);

-- CreateIndex
CREATE INDEX ownership_period_asset_id_started_at_idx ON ownership_period(asset_id, started_at);

-- CreateIndex
CREATE UNIQUE INDEX asset_record_grant_unique ON asset_record_grant(asset_id, source_workspace_id, recipient_workspace_id, category);

-- CreateIndex
CREATE INDEX location_workspace_id_idx ON location(workspace_id);

-- CreateIndex
CREATE INDEX department_workspace_id_idx ON department(workspace_id);

-- CreateIndex
CREATE INDEX asset_assignment_asset_id_returned_at_idx ON asset_assignment(asset_id, returned_at);

-- CreateIndex
CREATE INDEX asset_assignment_member_id_idx ON asset_assignment(member_id);

-- CreateIndex
CREATE INDEX asset_movement_asset_id_moved_at_idx ON asset_movement(asset_id, moved_at);

-- CreateIndex
CREATE INDEX notification_user_id_read_at_created_at_idx ON notification(user_id, read_at, created_at);

-- CreateIndex
CREATE INDEX audit_log_workspace_id_created_at_idx ON audit_log(workspace_id, created_at);

-- CreateIndex
CREATE INDEX audit_log_actor_id_created_at_idx ON audit_log(actor_id, created_at);

-- AddForeignKey
ALTER TABLE session ADD CONSTRAINT session_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE auth_token ADD CONSTRAINT auth_token_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE workspace_member ADD CONSTRAINT workspace_member_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspace(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE workspace_member ADD CONSTRAINT workspace_member_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE workspace_invitation ADD CONSTRAINT workspace_invitation_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspace(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_category ADD CONSTRAINT asset_category_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspace(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_category ADD CONSTRAINT asset_category_parent_id_fkey FOREIGN KEY (parent_id) REFERENCES asset_category(id) ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset ADD CONSTRAINT asset_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspace(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset ADD CONSTRAINT asset_category_id_fkey FOREIGN KEY (category_id) REFERENCES asset_category(id) ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset ADD CONSTRAINT asset_location_id_fkey FOREIGN KEY (location_id) REFERENCES location(id) ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE qr_code ADD CONSTRAINT qr_code_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE purchase ADD CONSTRAINT purchase_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE document ADD CONSTRAINT document_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE document_version ADD CONSTRAINT document_version_document_id_fkey FOREIGN KEY (document_id) REFERENCES document(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE warranty ADD CONSTRAINT warranty_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE warranty ADD CONSTRAINT warranty_component_id_fkey FOREIGN KEY (component_id) REFERENCES asset_component(id) ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE warranty_claim ADD CONSTRAINT warranty_claim_warranty_id_fkey FOREIGN KEY (warranty_id) REFERENCES warranty(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE maintenance_plan ADD CONSTRAINT maintenance_plan_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE usage_reading ADD CONSTRAINT usage_reading_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE maintenance_record ADD CONSTRAINT maintenance_record_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE maintenance_record ADD CONSTRAINT maintenance_record_plan_id_fkey FOREIGN KEY (plan_id) REFERENCES maintenance_plan(id) ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE repair ADD CONSTRAINT repair_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE service_invitation ADD CONSTRAINT service_invitation_repair_id_fkey FOREIGN KEY (repair_id) REFERENCES repair(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_component ADD CONSTRAINT asset_component_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_component ADD CONSTRAINT asset_component_replaces_id_fkey FOREIGN KEY (replaces_id) REFERENCES asset_component(id) ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE inspection ADD CONSTRAINT inspection_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_event ADD CONSTRAINT asset_event_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE ownership_transfer ADD CONSTRAINT ownership_transfer_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE ownership_period ADD CONSTRAINT ownership_period_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_record_grant ADD CONSTRAINT asset_record_grant_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE location ADD CONSTRAINT location_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspace(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE department ADD CONSTRAINT department_workspace_id_fkey FOREIGN KEY (workspace_id) REFERENCES workspace(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_assignment ADD CONSTRAINT asset_assignment_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE asset_movement ADD CONSTRAINT asset_movement_asset_id_fkey FOREIGN KEY (asset_id) REFERENCES asset(id) ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE notification ADD CONSTRAINT notification_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE ON UPDATE CASCADE;

-- Only one open transfer per asset.
CREATE UNIQUE INDEX ownership_transfer_one_pending_per_asset
  ON ownership_transfer (asset_id) WHERE status = 'PENDING';

-- Audit entries cannot be rewritten or removed by the application.
CREATE FUNCTION forbid_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'AuditLog is append-only';
END;
$$;

CREATE TRIGGER audit_log_append_only
  BEFORE UPDATE OR DELETE ON audit_log
  FOR EACH ROW EXECUTE FUNCTION forbid_audit_change();
