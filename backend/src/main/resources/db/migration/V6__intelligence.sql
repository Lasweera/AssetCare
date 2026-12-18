CREATE TABLE asset_cost (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    asset_id UUID NOT NULL REFERENCES asset(id),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    kind TEXT NOT NULL CHECK (kind IN ('INSURANCE', 'RENTAL', 'DOWNTIME', 'PARTS', 'OTHER', 'RECOVERY')),
    amount DECIMAL(14,2) NOT NULL CHECK (amount > 0),
    currency CHAR(3) NOT NULL,
    incurred_on DATE NOT NULL,
    note TEXT,
    created_by_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    voided_at TIMESTAMPTZ
);
CREATE INDEX asset_cost_workspace_idx ON asset_cost(workspace_id, asset_id);

CREATE TABLE asset_insurance (
    asset_id UUID NOT NULL REFERENCES asset(id),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    replacement_value DECIMAL(14,2),
    currency CHAR(3),
    insurer TEXT,
    policy_number TEXT,
    insured_until DATE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (asset_id, workspace_id)
);

CREATE TABLE recall_notice (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    workspace_id UUID NOT NULL REFERENCES workspace(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    authority TEXT NOT NULL,
    announced_on DATE NOT NULL,
    brand TEXT NOT NULL,
    model TEXT NOT NULL,
    serial_from TEXT,
    serial_to TEXT,
    risk TEXT NOT NULL,
    recommended_action TEXT NOT NULL,
    source_url TEXT NOT NULL,
    checked_on DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE recall_review (
    recall_id UUID NOT NULL REFERENCES recall_notice(id) ON DELETE CASCADE,
    asset_id UUID NOT NULL REFERENCES asset(id),
    status TEXT NOT NULL CHECK (status IN ('REVIEWED', 'RESOLVED', 'NOT_AFFECTED')),
    note TEXT,
    reviewed_by_id UUID NOT NULL,
    reviewed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (recall_id, asset_id)
);

-- Every amount that counts towards ownership cost, in one place. Recoveries are negative.
-- A repair that is not finished is only an estimate.
CREATE VIEW cost_line AS
    SELECT asset_id, workspace_id, 'PURCHASE' AS kind, currency, price AS amount,
        coalesce(purchased_on, created_at::date) AS occurred_on, false AS estimate
    FROM purchase WHERE price IS NOT NULL AND currency IS NOT NULL
    UNION ALL
    SELECT asset_id, workspace_id, 'MAINTENANCE', currency, cost, completed_at::date, false
    FROM maintenance_record WHERE cost IS NOT NULL AND status = 'COMPLETED'
    UNION ALL
    SELECT asset_id, workspace_id, 'REPAIR', currency, coalesce(labour_cost, 0) + coalesce(parts_cost, 0),
        coalesce(completed_on, created_at::date), status <> 'COMPLETED'
    FROM repair WHERE currency IS NOT NULL AND (labour_cost IS NOT NULL OR parts_cost IS NOT NULL)
        AND status NOT IN ('CANCELLED', 'REJECTED')
    UNION ALL
    SELECT asset_id, workspace_id, CASE WHEN kind = 'RECOVERY' THEN 'RECOVERY' ELSE 'OTHER' END, currency,
        CASE WHEN kind = 'RECOVERY' THEN -amount ELSE amount END, incurred_on, false
    FROM asset_cost WHERE voided_at IS NULL;
