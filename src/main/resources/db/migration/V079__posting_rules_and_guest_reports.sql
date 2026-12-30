-- One row: what guests may write. Moderators switch it from the console.
CREATE TABLE posting_setting (
  id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  guest_posts_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  guest_comments_enabled BOOLEAN NOT NULL DEFAULT TRUE
);
INSERT INTO posting_setting (id) VALUES (1);

-- Words are stored the way they are compared: lower case, letters and digits only.
CREATE TABLE banned_word (
  word VARCHAR(40) PRIMARY KEY CHECK (char_length(word) >= 2),
  created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- A guest report has no reporter.
ALTER TABLE trust_report ALTER COLUMN reporter_member_id DROP NOT NULL;
