-- How many likes put a post on a board's popular list. ALL is the front page and the board of all
-- animals. A board without a row uses the default in PopularThresholds.
CREATE TABLE popular_threshold (
    board_code VARCHAR(40) PRIMARY KEY,
    min_likes INTEGER NOT NULL CHECK (min_likes BETWEEN 1 AND 1000)
);

-- The partial indexes of V071 only serve thresholds of 10 and 20 or more; this one serves the rest.
CREATE INDEX engagement_like_count_newest_ix
    ON engagement_like_count (publication_created_at DESC, publication_id DESC) INCLUDE (like_count);
