-- Listings, adoptions and lost pets have photos too. As with comments, the application checks the post.
ALTER TABLE upload_asset
    ADD COLUMN content_kind VARCHAR(20) NULL,
    ADD COLUMN content_id UUID NULL;

ALTER TABLE upload_asset
    ADD CONSTRAINT upload_asset_content_kind_ck CHECK (
        content_kind IN ('MARKETPLACE', 'ADOPTION', 'LOST_FOUND')
    ),
    ADD CONSTRAINT upload_asset_single_target_ck CHECK (
        (content_kind IS NULL AND content_id IS NULL)
        OR (content_kind IS NOT NULL AND content_id IS NOT NULL AND publication_id IS NULL)
    );

CREATE INDEX upload_asset_publication_ix
    ON upload_asset (publication_id, status, created_at ASC, id ASC)
    WHERE publication_id IS NOT NULL;
CREATE INDEX upload_asset_content_ix
    ON upload_asset (content_id, content_kind, status, created_at ASC, id ASC)
    WHERE content_id IS NOT NULL;
