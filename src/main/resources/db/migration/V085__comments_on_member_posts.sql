-- Comments also belong to listings, adoptions, lost pets, gatherings, care requests and volunteering.
-- Those live in six tables, so the application checks that the post exists and is visible.
ALTER TABLE engagement_comment
    ALTER COLUMN publication_id DROP NOT NULL,
    ADD COLUMN content_kind VARCHAR(20) NULL,
    ADD COLUMN content_id UUID NULL;

ALTER TABLE engagement_comment
    ADD CONSTRAINT engagement_comment_content_kind_ck CHECK (
        content_kind IN ('MARKETPLACE', 'ADOPTION', 'LOST_FOUND', 'GATHERING', 'CARE_REQUEST', 'VOLUNTEER')
    ),
    ADD CONSTRAINT engagement_comment_single_target_ck CHECK (
        (publication_id IS NOT NULL AND content_kind IS NULL AND content_id IS NULL)
        OR (publication_id IS NULL AND content_kind IS NOT NULL AND content_id IS NOT NULL)
    );

CREATE INDEX engagement_comment_content_created_ix
    ON engagement_comment (content_id, content_kind, lifecycle, created_at ASC, id ASC)
    WHERE content_id IS NOT NULL;
