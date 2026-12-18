ALTER TABLE notification ADD COLUMN category TEXT NOT NULL DEFAULT 'BUSINESS',
    ADD COLUMN asset_id UUID REFERENCES asset(id) ON DELETE CASCADE,
    ADD COLUMN dedupe_key TEXT,
    ADD COLUMN in_app BOOLEAN NOT NULL DEFAULT true,
    ADD COLUMN email_pending BOOLEAN NOT NULL DEFAULT false;
CREATE UNIQUE INDEX notification_once_key ON notification(user_id, dedupe_key);
CREATE INDEX notification_email_idx ON notification(user_id) WHERE email_pending;

CREATE TABLE notification_preference (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category TEXT NOT NULL,
    in_app BOOLEAN NOT NULL,
    email BOOLEAN NOT NULL,
    PRIMARY KEY (user_id, category)
);
CREATE TABLE notification_setting (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    remind_days_before INTEGER NOT NULL DEFAULT 30 CHECK (remind_days_before BETWEEN 1 AND 365),
    quiet_from SMALLINT CHECK (quiet_from BETWEEN 0 AND 23),
    quiet_to SMALLINT CHECK (quiet_to BETWEEN 0 AND 23)
);
CREATE TABLE workspace_mute (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, workspace_id)
);

ALTER TABLE asset ADD COLUMN barcode TEXT,
    ADD COLUMN external_product_id TEXT,
    ADD COLUMN condition_label TEXT,
    ADD COLUMN photo_document_id UUID REFERENCES document(id) ON DELETE SET NULL;
CREATE INDEX asset_barcode_idx ON asset(workspace_id, barcode);

CREATE TABLE saved_filter (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    query TEXT NOT NULL,
    UNIQUE (user_id, workspace_id, name)
);

ALTER TABLE maintenance_plan ADD COLUMN purpose TEXT NOT NULL DEFAULT 'MAINTENANCE'
    CHECK (purpose IN ('MAINTENANCE', 'INSPECTION'));

CREATE TABLE workspace_logo (
    workspace_id UUID PRIMARY KEY REFERENCES workspace(id) ON DELETE CASCADE,
    mime_type TEXT NOT NULL,
    content BYTEA NOT NULL
);
