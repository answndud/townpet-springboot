-- Lets operators stop a guest who keeps posting. The address itself is never stored: sender_key is a
-- keyed hash of it, removed 30 days after the guest wrote.
ALTER TABLE guest_author ADD COLUMN sender_key VARCHAR(43);

CREATE INDEX guest_author_sender_ix ON guest_author (created_at) WHERE sender_key IS NOT NULL;

CREATE TABLE guest_block (
    id UUID PRIMARY KEY,
    sender_key VARCHAR(43) NOT NULL UNIQUE,
    content_kind VARCHAR(20) NOT NULL CHECK (content_kind IN ('PUBLICATION', 'COMMENT')),
    content_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

-- What guests wrote and from where, for blocking only.
CREATE VIEW guest_content_sender AS
SELECT CAST('PUBLICATION' AS text) AS kind, p.id, g.sender_key
  FROM publication p JOIN guest_author g ON g.id = p.guest_author_id
UNION ALL
SELECT 'COMMENT', c.id, g.sender_key
  FROM engagement_comment c JOIN guest_author g ON g.id = c.guest_author_id;

-- The draft of the privacy policy says so. A draft that was rewritten in the console stays as it is.
UPDATE policy_document
SET draft_body = replace(replace(draft_body,
    E'\n- 이용 통계:',
    E'\n- 비회원 광고 차단: 비회원이 글이나 댓글을 쓰면 접속 주소를 원래 값을 알 수 없는 형태로 바꿔 함께 저장합니다. 운영자가 광고를 반복해서 올리는 사람의 새 글을 막는 데만 씁니다.\n- 이용 통계:'),
    E'\n- 검색한 단어: 30일',
    E'\n- 비회원 광고 차단용으로 바꾼 접속 주소: 글이나 댓글을 쓴 날부터 30일. 운영자가 막았으면 막은 동안(7일)에도 보관합니다.\n- 검색한 단어: 30일')
WHERE policy_key = 'PRIVACY';
