-- Where the small version of a photo is, which lists show. Null for a photo that has none: a PDF,
-- a photo that is small already, or one from before this column.
ALTER TABLE upload_asset ADD COLUMN thumbnail_key VARCHAR(255);
