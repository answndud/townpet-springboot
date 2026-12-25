-- The time step of the last accepted code. A code of that step or an earlier one is a replay.
ALTER TABLE identity_mfa_factor ADD COLUMN last_used_step BIGINT;
