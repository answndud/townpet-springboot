-- Moderators stop sign-up or members' writing for a while when something goes wrong.
ALTER TABLE posting_setting
    ADD COLUMN member_writing_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN sign_up_enabled BOOLEAN NOT NULL DEFAULT TRUE;
