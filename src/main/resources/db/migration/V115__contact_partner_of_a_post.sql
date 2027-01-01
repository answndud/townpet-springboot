-- The member whom the author picked from the comments to share a contact note with.
ALTER TABLE adoption_listing ADD COLUMN contact_member_id UUID REFERENCES member_account (id);
ALTER TABLE lost_found_alert ADD COLUMN contact_member_id UUID REFERENCES member_account (id);

ALTER TABLE contact_memo DROP CONSTRAINT contact_memo_kind_check;
ALTER TABLE contact_memo ADD CONSTRAINT contact_memo_kind_check
    CHECK (kind IN ('CARE', 'VOLUNTEER', 'MARKETPLACE', 'ADOPTION', 'LOST_FOUND'));

-- The draft of the privacy policy says so. A draft that was rewritten in the console stays as it is.
UPDATE policy_document
SET draft_body = replace(replace(draft_body,
    '돌봄, 봉사, 거래를 약속한 두 회원이 함께 쓰는 연락 메모와 거래 상대로 고른 회원.',
    '돌봄, 봉사, 거래를 약속했거나 입양, 찾습니다 글에서 연락하기로 한 두 회원이 함께 쓰는 연락 메모와 거래나 연락 상대로 고른 회원.'),
    '봉사는 시작한 때부터 7일 뒤에 끝난 것으로 봅니다.',
    '봉사는 시작한 때부터 7일 뒤에, 입양과 찾습니다는 글쓴이가 글을 끝낸 때 끝난 것으로 봅니다.')
WHERE policy_key = 'PRIVACY';
