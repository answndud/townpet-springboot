-- A member who leaves keeps this row, because posts and comments stay and still point at it.
-- Everything that identifies the person is removed from it at that moment.
ALTER TABLE member_account ADD COLUMN deleted_at TIMESTAMPTZ;
