-- Run after seed.sql: every tenth publication gets 0 to 99 likes from the synthetic members.
INSERT INTO engagement_reaction (id, publication_id, author_member_id, type, created_at)
SELECT gen_random_uuid(), p.id, md5('perf-member-' || m)::uuid, 'LIKE', p.created_at
FROM publication p
CROSS JOIN LATERAL (
    SELECT substring(p.title FROM '[0-9]+$')::int AS number
) n
CROSS JOIN LATERAL generate_series(1, (n.number / 10) % 100) AS m
WHERE p.title LIKE 'perf-publication-%'
  AND n.number % 10 = 0;

VACUUM ANALYZE engagement_reaction;
VACUUM ANALYZE publication;
