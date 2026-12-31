-- Example posts should read like the others. Fixed ids and the original titles only, so nothing a
-- member wrote changes, and a database without the examples stays as it is.
UPDATE gathering AS post SET title = example.title, version = post.version + 1
  FROM (VALUES
          ('00000000-0000-4000-8000-00000000d201'::uuid, '망원 한강 저녁 산책 데모', '망원 한강 저녁 산책'),
          ('00000000-0000-4000-8000-00000000d202'::uuid, '초보 보호자 질문 모임 데모', '초보 보호자 질문 모임')
       ) AS example (id, old_title, title)
 WHERE post.id = example.id AND post.title = example.old_title;

UPDATE volunteer_opportunity AS post SET title = example.title, version = post.version + 1
  FROM (VALUES
          ('00000000-0000-4000-8000-00000000f201'::uuid, '보호소 산책 봉사 데모', '보호소 산책 봉사'),
          ('00000000-0000-4000-8000-00000000f202'::uuid, '입양 상담 안내 봉사 데모', '입양 상담 안내 봉사')
       ) AS example (id, old_title, title)
 WHERE post.id = example.id AND post.title = example.old_title;

UPDATE care_request AS post SET title = example.title, version = post.version + 1
  FROM (VALUES
          ('00000000-0000-4000-8000-00000000f401'::uuid, '주말 고양이 돌봄 요청 데모', '주말 고양이 돌봄 요청'),
          ('00000000-0000-4000-8000-00000000f402'::uuid, '저녁 산책 동행 매칭 데모', '저녁 산책 동행')
       ) AS example (id, old_title, title)
 WHERE post.id = example.id AND post.title = example.old_title;

-- V022 made the same two gatherings once more. Hidden, not deleted, so that operators can bring them
-- back, and only where the twin is up and no real member joined or commented.
UPDATE gathering AS post SET hidden_at = CURRENT_TIMESTAMP, version = post.version + 1
  FROM (VALUES
          ('0198f342-13d7-7000-8000-000000000401'::uuid, '00000000-0000-4000-8000-00000000d201'::uuid),
          ('0198f342-13d7-7000-8000-000000000402'::uuid, '00000000-0000-4000-8000-00000000d202'::uuid)
       ) AS example (id, twin_id)
 WHERE post.id = example.id
   AND post.hidden_at IS NULL
   AND EXISTS (SELECT 1 FROM gathering twin WHERE twin.id = example.twin_id AND twin.hidden_at IS NULL)
   AND NOT EXISTS (
         SELECT 1 FROM gathering_participant p JOIN member_account m ON m.id = p.member_id
          WHERE p.gathering_id = post.id AND lower(m.email) NOT LIKE '%@townpet.local')
   AND NOT EXISTS (
         SELECT 1 FROM engagement_comment c LEFT JOIN member_account m ON m.id = c.author_member_id
          WHERE c.content_id = post.id
            AND (m.id IS NULL OR lower(m.email) NOT LIKE '%@townpet.local'));

-- The example accounts gave their posts more likes than the posts have readers. Take back enough of
-- those to leave at most 7 likes for 10 views. Members' own likes stay, and the triggers of V071
-- keep the counts.
WITH example_post AS (
    SELECT p.id, COALESCE(metric.view_count, 0) * 7 / 10 AS most
      FROM publication p
      JOIN member_account author ON author.id = p.author_member_id
      LEFT JOIN publication_metric metric ON metric.publication_id = p.id
     WHERE lower(author.email) LIKE '%@townpet.local'
), ranked AS (
    SELECT r.id, is_example, most,
           row_number() OVER (
             PARTITION BY post.id ORDER BY is_example, md5(r.id::text)) AS place
      FROM example_post post
      JOIN engagement_reaction r ON r.publication_id = post.id AND r.type = 'LIKE'
      JOIN member_account giver ON giver.id = r.author_member_id
     CROSS JOIN LATERAL (SELECT lower(giver.email) LIKE '%@townpet.local' AS is_example) kind
)
DELETE FROM engagement_reaction
 WHERE id IN (SELECT id FROM ranked WHERE is_example AND place > most);
