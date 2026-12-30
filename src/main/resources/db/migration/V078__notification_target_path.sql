-- The page a notification leads to. Older notifications have none.
ALTER TABLE notification ADD COLUMN target_path VARCHAR(200);
