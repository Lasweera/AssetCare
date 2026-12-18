-- The recipient is proved by signing in with the invited, verified email, so no token is needed.
ALTER TABLE ownership_transfer DROP COLUMN token_hash;
ALTER TABLE ownership_transfer ALTER COLUMN shared_categories DROP DEFAULT;
ALTER TABLE ownership_transfer ALTER COLUMN shared_categories TYPE text[] USING shared_categories::text[];

-- Assets registered before ownership was tracked.
INSERT INTO ownership_period (asset_id, workspace_id, started_at)
SELECT a.id, a.workspace_id, a.created_at FROM asset a
WHERE NOT EXISTS (SELECT 1 FROM ownership_period p WHERE p.asset_id = a.id);
