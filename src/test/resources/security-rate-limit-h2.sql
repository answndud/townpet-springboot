CREATE TABLE IF NOT EXISTS security_rate_limit_window (
    bucket VARCHAR(80) NOT NULL,
    rate_key VARCHAR(255) NOT NULL,
    window_started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    request_count INTEGER NOT NULL,
    PRIMARY KEY (bucket, rate_key),
    CHECK (request_count >= 1)
);

CREATE INDEX IF NOT EXISTS security_rate_limit_window_started_ix
    ON security_rate_limit_window (window_started_at);

CREATE TABLE IF NOT EXISTS posting_setting (
  id SMALLINT PRIMARY KEY,
  guest_posts_enabled BOOLEAN NOT NULL,
  guest_comments_enabled BOOLEAN NOT NULL,
  member_writing_enabled BOOLEAN DEFAULT TRUE NOT NULL,
  sign_up_enabled BOOLEAN DEFAULT TRUE NOT NULL
);
MERGE INTO posting_setting (id, guest_posts_enabled, guest_comments_enabled) VALUES (1, TRUE, TRUE);
CREATE TABLE IF NOT EXISTS banned_word (word VARCHAR(40) PRIMARY KEY);

CREATE TABLE IF NOT EXISTS mail_delivery (
    id UUID PRIMARY KEY,
    delivered BOOLEAN NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
