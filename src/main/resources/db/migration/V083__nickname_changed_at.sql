-- A member may change the nickname once in 30 days; null until the first change.
ALTER TABLE member_account ADD COLUMN nickname_changed_at TIMESTAMPTZ;
