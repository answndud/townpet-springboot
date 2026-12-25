-- The feed and detail pages now show author nicknames, so the V003 demo identities need natural ones.
-- Matching the original nickname as well as the id leaves any name changed since then alone.
UPDATE member_account AS member
   SET nickname = demo.nickname
  FROM (VALUES
          ('00000000-0000-4000-8000-000000000201'::uuid, 'demo-member-1', '망원산책'),
          ('00000000-0000-4000-8000-000000000202'::uuid, 'demo-member-2', '보리네집'),
          ('00000000-0000-4000-8000-000000000203'::uuid, 'demo-member-3', '창가자리'),
          ('00000000-0000-4000-8000-000000000204'::uuid, 'demo-moderator', '동네지기')
       ) AS demo (id, original_nickname, nickname)
 WHERE member.id = demo.id
   AND member.nickname = demo.original_nickname;
