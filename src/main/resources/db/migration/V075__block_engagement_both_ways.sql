-- A block now stops comments, reactions and bookmarks whichever member made it.
CREATE OR REPLACE FUNCTION assert_engagement_allowed(publication_id UUID, actor_member UUID)
RETURNS void
LANGUAGE plpgsql
AS $$
DECLARE
    publication_author UUID;
BEGIN
    SELECT p.author_member_id
      INTO publication_author
      FROM publication p
     WHERE p.id = publication_id
       AND p.lifecycle = 'ACTIVE';

    IF publication_author IS NOT NULL
       AND EXISTS (
           SELECT 1
             FROM relationship_block b
            WHERE (b.blocker_member_id = actor_member AND b.blocked_member_id = publication_author)
               OR (b.blocker_member_id = publication_author AND b.blocked_member_id = actor_member)
       ) THEN
        RAISE EXCEPTION 'engagement is blocked by publication author policy'
            USING ERRCODE = '23514';
    END IF;
    RETURN;
END;
$$;
