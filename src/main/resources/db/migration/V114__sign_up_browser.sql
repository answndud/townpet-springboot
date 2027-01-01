-- The hash of a cookie given to the browser of the last sign-up. In that browser the link of the
-- email is enough; elsewhere the password is asked for, because someone else may have signed up
-- with this address. Empty again once the email is verified.
ALTER TABLE identity_credential ADD COLUMN sign_up_browser_hash VARCHAR(64);

-- The draft of the privacy policy lists the cookies. What readers see changes only on publishing.
UPDATE policy_document
SET draft_body = replace(
    draft_body,
    '- TOWNPET_STEP_UP: 비회원의 글쓰기 확인. 5분',
    '- TOWNPET_STEP_UP: 비회원의 글쓰기 확인. 5분' || chr(10)
        || '- TOWNPET_SIGN_UP: 가입한 브라우저에서 메일 인증을 마치면 바로 로그인. 1일')
WHERE policy_key = 'PRIVACY'
  AND position('TOWNPET_SIGN_UP' IN draft_body) = 0;
