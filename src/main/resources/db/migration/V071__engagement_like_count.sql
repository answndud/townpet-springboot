-- Popular lists need "posts with at least N likes, newest first". Keeping one counter row per liked
-- post makes that an index range scan instead of an aggregate over every like ever given.
--
-- Block writes to both tables until commit, so no like can fall between the backfill and the triggers.
-- Reads continue.
LOCK TABLE publication, engagement_reaction IN SHARE ROW EXCLUSIVE MODE;

CREATE TABLE engagement_like_count (
    publication_id UUID NOT NULL,
    publication_created_at TIMESTAMPTZ NOT NULL,
    like_count BIGINT NOT NULL,
    CONSTRAINT engagement_like_count_ck CHECK (like_count >= 0)
);

INSERT INTO engagement_like_count (publication_id, publication_created_at, like_count)
SELECT likes.publication_id, p.created_at, likes.like_count
  FROM (SELECT r.publication_id, count(*) AS like_count
          FROM engagement_reaction r
         WHERE r.type = 'LIKE'
         GROUP BY r.publication_id) likes
  JOIN publication p ON p.id = likes.publication_id;

ALTER TABLE engagement_like_count
    ADD CONSTRAINT engagement_like_count_pk PRIMARY KEY (publication_id),
    ADD CONSTRAINT engagement_like_count_publication_fk FOREIGN KEY (publication_id)
        REFERENCES publication (id) ON DELETE CASCADE;

-- The predicates repeat the thresholds in PublicationFeed (20) and CommunityFeed (10). A changed
-- threshold still returns correct results, but needs a matching index to stay fast.
CREATE INDEX engagement_like_count_hot_ix
    ON engagement_like_count (publication_created_at DESC, publication_id DESC)
    WHERE like_count >= 20;

CREATE INDEX engagement_like_count_community_popular_ix
    ON engagement_like_count (publication_created_at DESC, publication_id DESC)
    WHERE like_count >= 10;

-- Triggers rather than service code: fixtures and maintenance scripts write reactions in plain SQL.
-- Reactions are only ever inserted and deleted, never updated.
CREATE FUNCTION count_added_likes() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    INSERT INTO engagement_like_count AS total (publication_id, publication_created_at, like_count)
    SELECT p.id, p.created_at, count(*)
      FROM changed_reaction r
      JOIN publication p ON p.id = r.publication_id
     WHERE r.type = 'LIKE'
     GROUP BY p.id, p.created_at
     ORDER BY p.id
    ON CONFLICT (publication_id)
    DO UPDATE SET like_count = total.like_count + EXCLUDED.like_count;
    RETURN NULL;
END;
$$;

CREATE FUNCTION count_removed_likes() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE engagement_like_count total
       SET like_count = total.like_count - removed.like_count
      FROM (SELECT r.publication_id, count(*) AS like_count
              FROM changed_reaction r
             WHERE r.type = 'LIKE'
             GROUP BY r.publication_id) removed
     WHERE total.publication_id = removed.publication_id;
    RETURN NULL;
END;
$$;

CREATE TRIGGER engagement_reaction_like_added
    AFTER INSERT ON engagement_reaction
    REFERENCING NEW TABLE AS changed_reaction
    FOR EACH STATEMENT EXECUTE FUNCTION count_added_likes();

CREATE TRIGGER engagement_reaction_like_removed
    AFTER DELETE ON engagement_reaction
    REFERENCING OLD TABLE AS changed_reaction
    FOR EACH STATEMENT EXECUTE FUNCTION count_removed_likes();

-- The application never changes created_at, but demo refreshes do.
CREATE FUNCTION sync_like_count_created_at() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE engagement_like_count
       SET publication_created_at = NEW.created_at
     WHERE publication_id = NEW.id;
    RETURN NULL;
END;
$$;

CREATE TRIGGER publication_like_count_created_at
    AFTER UPDATE OF created_at ON publication
    FOR EACH ROW WHEN (OLD.created_at IS DISTINCT FROM NEW.created_at)
    EXECUTE FUNCTION sync_like_count_created_at();

ANALYZE engagement_like_count;
