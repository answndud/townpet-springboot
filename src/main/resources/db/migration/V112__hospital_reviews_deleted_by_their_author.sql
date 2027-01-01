-- Like the other posts since V096: a reported review stays visible to operators after its author
-- deletes it. The author may then write about the same hospital again.
ALTER TABLE hospital_review
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT hospital_review_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
ALTER TABLE hospital_review DROP CONSTRAINT hospital_review_author_place_uq;
CREATE UNIQUE INDEX hospital_review_author_place_ux
    ON hospital_review (author_member_id, hospital_name, address) WHERE deleted_at IS NULL;
