-- A disabled member with an end time can sign in again after it; without one the suspension is permanent.
ALTER TABLE identity_credential
    ADD COLUMN suspended_until TIMESTAMPTZ,
    ADD COLUMN suspension_reason VARCHAR(500);

UPDATE identity_credential c
SET suspension_reason = (
    SELECT m.reason FROM moderation_action m
    WHERE m.target_member_id = c.member_id AND m.action = 'SANCTION'
    ORDER BY m.created_at DESC LIMIT 1)
WHERE NOT c.enabled;

CREATE INDEX moderation_action_member_ix ON moderation_action (target_member_id, created_at DESC);
