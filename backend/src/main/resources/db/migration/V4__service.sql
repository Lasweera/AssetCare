ALTER TABLE asset_component ADD COLUMN condition asset_condition;
ALTER TABLE asset_component ADD COLUMN repair_id UUID REFERENCES repair(id);
ALTER TABLE repair ADD COLUMN provider_name TEXT;
ALTER TABLE repair ADD COLUMN technician TEXT;
ALTER TABLE document ADD COLUMN record_id UUID;

-- As with transfers, the provider is proved by signing in with the invited, verified email.
ALTER TABLE service_invitation DROP COLUMN token_hash;
ALTER TABLE service_invitation ADD COLUMN invited_by_id UUID NOT NULL;
ALTER TABLE service_invitation ADD COLUMN accepted_by_id UUID;
CREATE UNIQUE INDEX service_invitation_live_key ON service_invitation(repair_id)
    WHERE status IN ('PENDING', 'ACCEPTED');
