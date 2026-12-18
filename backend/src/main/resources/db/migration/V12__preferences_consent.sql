ALTER TABLE users
    ADD COLUMN date_format TEXT NOT NULL DEFAULT 'AUTO' CHECK (date_format IN ('AUTO', 'DMY', 'MDY', 'YMD')),
    ADD COLUMN units TEXT NOT NULL DEFAULT 'METRIC' CHECK (units IN ('METRIC', 'IMPERIAL')),
    ADD COLUMN theme TEXT NOT NULL DEFAULT 'SYSTEM' CHECK (theme IN ('SYSTEM', 'LIGHT', 'DARK')),
    ADD COLUMN large_text BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN reduced_motion BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN default_workspace_id UUID REFERENCES workspace(id) ON DELETE SET NULL;

-- Append-only: what was agreed to, and when it was withdrawn. The newest row per purpose counts.
CREATE TABLE user_consent (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    purpose TEXT NOT NULL,
    granted BOOLEAN NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX user_consent_latest_idx ON user_consent(user_id, purpose, id DESC);

-- What a previous owner knew the asset as, so a later rename is not shown to them.
ALTER TABLE ownership_period ADD COLUMN asset_name TEXT;
