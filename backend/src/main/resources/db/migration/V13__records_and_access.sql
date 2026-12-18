ALTER TABLE asset
    ADD COLUMN asset_type TEXT,
    ADD COLUMN acquisition_method TEXT,
    ADD COLUMN ownership_status TEXT,
    ADD COLUMN status_label TEXT;

-- A workspace's own names for stages of use, each standing for one of the built-in statuses.
CREATE TABLE workspace_status (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    base asset_status NOT NULL,
    UNIQUE (workspace_id, name)
);

-- A manager limited to one place or team no longer sees the whole register.
-- No "on delete set null": removing a location must never widen what someone can see.
ALTER TABLE workspace_member
    ADD COLUMN limit_location_id UUID REFERENCES location(id),
    ADD COLUMN limit_department_id UUID REFERENCES department(id);

-- Single assets opened to a member who cannot see the whole register.
CREATE TABLE asset_share (
    workspace_id UUID NOT NULL,
    user_id UUID NOT NULL,
    asset_id UUID NOT NULL REFERENCES asset(id) ON DELETE CASCADE,
    can_write BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (asset_id, user_id),
    FOREIGN KEY (workspace_id, user_id) REFERENCES workspace_member(workspace_id, user_id) ON DELETE CASCADE
);

CREATE TABLE provider_verification (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    provider_name TEXT NOT NULL,
    organisation TEXT,
    evidence TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'IDENTITY_VERIFIED', 'ORGANISATION_VERIFIED', 'REJECTED')),
    note TEXT,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_by_id UUID REFERENCES users(id) ON DELETE SET NULL,
    decided_at TIMESTAMPTZ
);

-- Photographs the sender picked one by one, and who may therefore see them.
CREATE TABLE transfer_photo (
    transfer_id UUID NOT NULL REFERENCES ownership_transfer(id) ON DELETE CASCADE,
    document_id UUID NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    PRIMARY KEY (transfer_id, document_id)
);
CREATE TABLE photo_grant (
    asset_id UUID NOT NULL REFERENCES asset(id) ON DELETE CASCADE,
    recipient_workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    document_id UUID NOT NULL REFERENCES document(id) ON DELETE CASCADE,
    PRIMARY KEY (recipient_workspace_id, document_id)
);

ALTER TABLE notification_preference ADD COLUMN push BOOLEAN NOT NULL DEFAULT true;
