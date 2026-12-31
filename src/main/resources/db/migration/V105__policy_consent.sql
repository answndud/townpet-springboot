-- Every text that was public, so that a consent can be traced to the words the member agreed to.
CREATE TABLE policy_version (
    policy_key VARCHAR(40) NOT NULL REFERENCES policy_document (policy_key),
    version INTEGER NOT NULL CHECK (version > 0),
    title VARCHAR(160) NOT NULL,
    body VARCHAR(20000) NOT NULL,
    -- Unknown for the texts that were public before this table.
    published_at TIMESTAMPTZ,
    PRIMARY KEY (policy_key, version)
);

ALTER TABLE policy_document ADD COLUMN version INTEGER NOT NULL DEFAULT 1;

INSERT INTO policy_version (policy_key, version, title, body, published_at)
SELECT policy_key, version, title, body, published_at FROM policy_document;

-- Members from before this table have no rows: nobody recorded what they agreed to.
CREATE TABLE member_policy_consent (
    member_id UUID NOT NULL REFERENCES member_account (id) ON DELETE CASCADE,
    policy_key VARCHAR(40) NOT NULL,
    version INTEGER NOT NULL,
    agreed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (member_id, policy_key, version),
    FOREIGN KEY (policy_key, version) REFERENCES policy_version (policy_key, version)
);

-- The draft of the privacy policy says so. A draft that was rewritten in the console stays as it is.
UPDATE policy_document
SET draft_body = replace(replace(replace(draft_body,
    E'\n- 회원이 원할 때: 자기소개',
    E'\n- 가입할 때 남기는 기록: 동의한 이용약관과 개인정보 처리방침의 버전, 동의한 시각. 동의한 내용을 확인하는 데 씁니다.\n- 회원이 원할 때: 자기소개'),
    '- 계정 정보와 프로필: 탈퇴할 때까지',
    '- 계정 정보, 프로필, 동의 기록: 탈퇴할 때까지'),
    '받은 알림, 저장한 글, 팔로우, 내가 한 차단',
    '동의 기록, 받은 알림, 저장한 글, 팔로우, 내가 한 차단')
WHERE policy_key = 'PRIVACY';
