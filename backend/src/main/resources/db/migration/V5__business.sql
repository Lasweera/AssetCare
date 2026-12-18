ALTER TABLE workspace ADD COLUMN industry TEXT, ADD COLUMN contact_email TEXT,
    ADD COLUMN contact_phone TEXT, ADD COLUMN address TEXT;

ALTER TABLE location ADD COLUMN archived_at TIMESTAMPTZ;
CREATE UNIQUE INDEX location_name_key ON location(workspace_id, lower(name)) WHERE archived_at IS NULL;
ALTER TABLE department ADD COLUMN kind TEXT NOT NULL DEFAULT 'DEPARTMENT'
    CHECK (kind IN ('DEPARTMENT', 'TEAM', 'PROJECT'));
ALTER TABLE department ADD COLUMN archived_at TIMESTAMPTZ;
CREATE UNIQUE INDEX department_name_key ON department(workspace_id, kind, lower(name)) WHERE archived_at IS NULL;

ALTER TABLE workspace_member ADD COLUMN department_id UUID REFERENCES department(id),
    ADD COLUMN location_id UUID REFERENCES location(id),
    ADD COLUMN job_title TEXT,
    ADD COLUMN suspended BOOLEAN NOT NULL DEFAULT false;


-- Names are copied so the history still reads after someone leaves.
ALTER TABLE asset_assignment ADD COLUMN assignee_name TEXT NOT NULL,
    ADD COLUMN due_back_on DATE,
    ADD COLUMN note TEXT,
    ADD COLUMN return_condition asset_condition,
    ADD COLUMN return_note TEXT;
CREATE UNIQUE INDEX asset_assignment_open_key ON asset_assignment(asset_id) WHERE returned_at IS NULL;

ALTER TABLE asset_movement ADD COLUMN status TEXT NOT NULL DEFAULT 'APPROVED'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    ADD COLUMN custodian_name TEXT,
    ADD COLUMN decided_by_id UUID,
    ADD COLUMN decided_at TIMESTAMPTZ;
CREATE UNIQUE INDEX asset_movement_pending_key ON asset_movement(asset_id) WHERE status = 'PENDING';

CREATE TABLE asset_audit (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    location_id UUID REFERENCES location(id),
    scheduled_on DATE,
    status TEXT NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'COMPLETED')),
    created_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ
);
CREATE INDEX asset_audit_workspace_idx ON asset_audit(workspace_id, created_at);

CREATE TABLE asset_audit_item (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    audit_id UUID NOT NULL REFERENCES asset_audit(id) ON DELETE CASCADE,
    asset_id UUID NOT NULL REFERENCES asset(id),
    expected_location_id UUID REFERENCES location(id),
    expected BOOLEAN NOT NULL DEFAULT true,
    result TEXT NOT NULL DEFAULT 'PENDING' CHECK (result IN ('PENDING', 'FOUND', 'MISSING')),
    found_location_id UUID REFERENCES location(id),
    condition asset_condition,
    note TEXT,
    verified_by_id UUID,
    verified_at TIMESTAMPTZ,
    resolution TEXT,
    UNIQUE (audit_id, asset_id)
);
