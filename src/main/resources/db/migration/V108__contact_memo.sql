-- The member whom the seller keeps a reserved listing for.
ALTER TABLE market_listing ADD COLUMN buyer_member_id UUID REFERENCES member_account (id);

-- One note that the two members of an agreement share: an accepted care assignment or volunteer
-- application, or a reserved listing. It names both, so that it never shows to a later partner.
CREATE TABLE contact_memo (
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('CARE', 'VOLUNTEER', 'MARKETPLACE')),
    agreement_id UUID NOT NULL,
    owner_member_id UUID NOT NULL REFERENCES member_account (id),
    partner_member_id UUID NOT NULL REFERENCES member_account (id),
    body VARCHAR(1000) NOT NULL,
    updated_by UUID NOT NULL REFERENCES member_account (id),
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL,
    PRIMARY KEY (kind, agreement_id)
);

-- The draft of the privacy policy says so. A draft that was rewritten in the console stays as it is.
UPDATE policy_document
SET draft_body = replace(replace(replace(replace(draft_body,
    E'\n- 비회원이 쓸 때:',
    E'\n- 약속이 정해진 뒤(선택): 돌봄, 봉사, 거래를 약속한 두 회원이 함께 쓰는 연락 메모와 거래 상대로 고른 회원. 메모는 사이트에서 두 사람에게만 보입니다.\n- 비회원이 쓸 때:'),
    '주민등록번호와 전화번호는 받지 않습니다.',
    '주민등록번호와 전화번호는 따로 받지 않습니다. 다만 연락 메모에 전화번호를 적으면 그대로 저장됩니다.'),
    E'\n- 메일 발송 횟수 기록',
    E'\n- 연락 메모: 약속이 끝나거나 취소되면 바로 볼 수 없게 하고 하루 안에 지웁니다. 봉사는 시작한 때부터 7일 뒤에 끝난 것으로 봅니다. 약속이 끝나지 않아도 마지막으로 고친 날부터 90일이 지나면 지웁니다.\n- 메일 발송 횟수 기록'),
    '팔로우, 내가 한 차단',
    '팔로우, 내가 한 차단, 연락 메모')
WHERE policy_key = 'PRIVACY';
