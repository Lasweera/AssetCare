CREATE TABLE idempotency_key (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    key TEXT NOT NULL,
    request_hash TEXT NOT NULL,
    status INTEGER,
    content_type TEXT,
    body BYTEA,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, key)
);

-- What changed, for devices catching up. The transaction id gives a cursor that cannot skip
-- a change which was still uncommitted when the cursor was taken.
CREATE TABLE change_log (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tx BIGINT NOT NULL DEFAULT (pg_current_xact_id()::text::bigint),
    workspace_id UUID NOT NULL,
    asset_id UUID NOT NULL,
    kind TEXT NOT NULL
);
CREATE INDEX change_log_cursor_idx ON change_log(workspace_id, tx);

CREATE FUNCTION log_change() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    item record;
    target uuid;
BEGIN
    IF TG_OP = 'DELETE' THEN item := OLD; ELSE item := NEW; END IF;
    IF TG_TABLE_NAME = 'asset' THEN target := item.id; ELSE target := item.asset_id; END IF;
    INSERT INTO change_log (workspace_id, asset_id, kind) VALUES (item.workspace_id, target, TG_ARGV[0]);
    -- A transfer must also reach the previous owner, so their devices drop the asset.
    IF TG_TABLE_NAME = 'asset' AND TG_OP = 'UPDATE' THEN
        IF OLD.workspace_id <> NEW.workspace_id THEN
            INSERT INTO change_log (workspace_id, asset_id, kind) VALUES (OLD.workspace_id, target, TG_ARGV[0]);
        END IF;
    END IF;
    RETURN NULL;
END $$;

CREATE TRIGGER asset_changes AFTER INSERT OR UPDATE ON asset FOR EACH ROW EXECUTE FUNCTION log_change('asset');
CREATE TRIGGER purchase_changes AFTER INSERT OR UPDATE OR DELETE ON purchase FOR EACH ROW EXECUTE FUNCTION log_change('purchases');
CREATE TRIGGER warranty_changes AFTER INSERT OR UPDATE OR DELETE ON warranty FOR EACH ROW EXECUTE FUNCTION log_change('warranties');
CREATE TRIGGER plan_changes AFTER INSERT OR UPDATE OR DELETE ON maintenance_plan FOR EACH ROW EXECUTE FUNCTION log_change('maintenance');
CREATE TRIGGER record_changes AFTER INSERT OR UPDATE OR DELETE ON maintenance_record FOR EACH ROW EXECUTE FUNCTION log_change('maintenance');
CREATE TRIGGER reading_changes AFTER INSERT ON usage_reading FOR EACH ROW EXECUTE FUNCTION log_change('maintenance');
CREATE TRIGGER repair_changes AFTER INSERT OR UPDATE OR DELETE ON repair FOR EACH ROW EXECUTE FUNCTION log_change('repairs');
CREATE TRIGGER inspection_changes AFTER INSERT OR UPDATE OR DELETE ON inspection FOR EACH ROW EXECUTE FUNCTION log_change('inspections');
CREATE TRIGGER component_changes AFTER INSERT OR UPDATE OR DELETE ON asset_component FOR EACH ROW EXECUTE FUNCTION log_change('components');
CREATE TRIGGER document_changes AFTER INSERT OR UPDATE OR DELETE ON document FOR EACH ROW EXECUTE FUNCTION log_change('documents');

INSERT INTO change_log (workspace_id, asset_id, kind) SELECT workspace_id, id, 'asset' FROM asset;

CREATE TABLE api_key (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    created_by_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    key_hash TEXT NOT NULL UNIQUE,
    can_write BOOLEAN NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE webhook (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    url TEXT NOT NULL,
    secret TEXT NOT NULL,
    topics TEXT[] NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE webhook_delivery (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    webhook_id UUID NOT NULL REFERENCES webhook(id) ON DELETE CASCADE,
    event_type TEXT NOT NULL,
    payload TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'DELIVERED', 'FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    response_status INTEGER,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX webhook_delivery_due_idx ON webhook_delivery(next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE handover (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    created_by_id UUID NOT NULL REFERENCES users(id),
    recipient_email TEXT NOT NULL,
    name TEXT NOT NULL,
    brand TEXT,
    model TEXT,
    serial_number TEXT,
    purchased_on DATE,
    price DECIMAL(14,2),
    currency CHAR(3),
    invoice_number TEXT,
    warranty_months INTEGER,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX handover_recipient_idx ON handover(recipient_email, status);
