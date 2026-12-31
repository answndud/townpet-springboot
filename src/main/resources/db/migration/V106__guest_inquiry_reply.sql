-- Where a guest wants the answer. Kept only until the answer is sent, the inquiry is closed without
-- one, or 90 days have passed.
ALTER TABLE correction_request
    ADD COLUMN reply_email VARCHAR(320),
    ADD COLUMN reply_status VARCHAR(10),
    ADD CONSTRAINT correction_request_reply_status_ck
        CHECK (reply_status IN ('WAITING', 'SENT', 'FAILED'));

CREATE INDEX correction_request_reply_email_ix ON correction_request (created_at)
    WHERE reply_email IS NOT NULL;

-- The draft of the privacy policy says so. A draft that was rewritten in the console stays as it is.
UPDATE policy_document
SET draft_body = replace(replace(replace(draft_body,
    E'\n- 목격 제보: 본 동네.',
    E'\n- 비회원이 문의할 때(선택): 답변 받을 이메일. 답변을 보내는 데만 씁니다.\n- 목격 제보: 본 동네.'),
    E'\n- 메일 발송 횟수 기록',
    E'\n- 비회원이 문의에 적은 이메일: 답변을 보내거나 답변 없이 문의를 끝낼 때까지. 늦어도 문의한 날부터 90일 뒤에는 지웁니다.\n- 메일 발송 횟수 기록'),
    '인증, 비밀번호 재설정, 알림 메일 발송.',
    '인증, 비밀번호 재설정, 알림, 문의 답변 메일 발송.')
WHERE policy_key = 'PRIVACY';
