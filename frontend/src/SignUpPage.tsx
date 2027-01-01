import { FormEvent, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi, policyApi, postingRulesApi } from "./api/client";
import { useAbortableRequest } from "./hooks/useAbortableRequest";
import { missingField } from "./utils/missingField";
import { rememberNext, useNextQuery } from "./utils/nextPath";
import { NICKNAME, NICKNAME_RULE, nicknameError } from "./utils/nickname";
import { PASSWORD, PASSWORD_ERROR, PASSWORD_RULE } from "./utils/password";

// The same rule as PasswordPolicy on the server.

const SIGN_UP_OFF = "운영자가 문제를 확인하는 동안 새 회원을 받지 않습니다. 이미 가입했다면 그대로 로그인할 수 있습니다.";

function failureMessage(error: unknown) {
  if (error instanceof ApiError) {
    const nicknameMessage = nicknameError(error);
    if (nicknameMessage) return nicknameMessage;
    if (error.problem.code === "POLICY_CHANGED") return "방금 약관이나 개인정보 처리방침이 바뀌었습니다. 새 내용을 확인하고 다시 동의해 주세요.";
    if (error.problem.code === "SIGN_UP_OFF") return SIGN_UP_OFF;
    if (error.problem.code === "SIGN_UP_LIMIT") return "이 인터넷 연결에서 한 시간에 가입할 수 있는 5번을 모두 썼습니다. 한 시간 뒤에 다시 시도해 주세요.";
    if (error.problem.code === "SIGN_UP_MAIL_LIMIT") return "오늘 보낼 수 있는 인증 메일을 거의 다 보냈습니다. 내일 다시 가입해 주세요.";
    if (error.problem.code === "ACCOUNT_MAIL_DAILY_LIMIT") return "지금 쓰는 인터넷에서 오늘 요청할 수 있는 메일을 모두 요청했습니다. 내일 다시 가입해 주세요.";
    if (error.status === 429) return "가입 시도가 많습니다. 잠시 후 다시 시도해 주세요.";
    if (error.status === 400) return "입력한 내용을 확인해 주세요. 이메일 주소와 비밀번호 조건이 맞아야 합니다.";
  }
  return "가입하지 못했습니다. 잠시 후 다시 시도해 주세요.";
}

export default function SignUpPage() {
  const [searchParams] = useSearchParams();
  const next = useNextQuery();
  const [email, setEmail] = useState("");
  const [nickname, setNickname] = useState("");
  const [password, setPassword] = useState("");
  const [passwordConfirm, setPasswordConfirm] = useState("");
  const [agreed, setAgreed] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  // The server records these versions, so they have to be the ones this page linked to.
  const { data: policies, error: policiesError, retry: reloadPolicies } = useAbortableRequest(
    (signal) => Promise.all([policyApi.get("TERMS", signal), policyApi.get("PRIVACY", signal)]), []);
  const { data: rules } = useAbortableRequest((signal) => postingRulesApi.get(signal), []);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    const name = nickname.trim().normalize("NFC");
    if (!NICKNAME.test(name)) return setError(NICKNAME_RULE);
    if (!PASSWORD.test(password)) return setError(PASSWORD_ERROR);
    if (password !== passwordConfirm) return setError("비밀번호가 서로 다릅니다.");
    if (!agreed) return setError("이용약관과 개인정보 처리방침에 동의해 주세요.");
    if (!policies) {
      if (policiesError) reloadPolicies();
      return setError("약관을 불러오고 있습니다. 잠시 후 다시 눌러 주세요.");
    }
    setSubmitting(true);
    setError(null);
    try {
      await authApi.register({ email: email.trim(), password, nickname: name, agreed, termsVersion: policies[0].version, privacyVersion: policies[1].version });
      rememberNext(searchParams.get("next"));
      setSentTo(email.trim());
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.problem.code === "POLICY_CHANGED") {
        setAgreed(false);
        reloadPolicies();
      }
      setError(failureMessage(requestError));
    } finally {
      setSubmitting(false);
    }
  }

  if (sentTo) {
    return (
      <AuthPageLayout title="인증 메일을 확인해 주세요">
        <div className="auth-form" role="status">
          <p><strong>{sentTo}</strong></p>
          <p>이 주소로 보낸 메일의 링크를 이 브라우저에서 열면 바로 로그인됩니다. 링크는 1시간 동안 쓸 수 있습니다.</p>
          <p>7일 안에 인증하지 않으면 다른 사람이 이 닉네임을 쓸 수 있습니다.</p>
          <p>메일이 오지 않으면 스팸함을 확인해 주세요. 이미 가입한 이메일에는 메일을 보내지 않습니다.</p>
        </div>
        <nav className="auth-links" aria-label="가입 다음 단계">
          <Link to={`/verify-email?email=${encodeURIComponent(sentTo)}`}>인증 메일 다시 받기</Link>
          <Link to={`/login${next}`}>로그인</Link>
        </nav>
      </AuthPageLayout>
    );
  }

  if (rules?.signUp === false) {
    return (
      <AuthPageLayout title="회원가입">
        <p role="status">{SIGN_UP_OFF}</p>
        <nav className="auth-links" aria-label="계정"><Link to={`/login${next}`}>로그인</Link></nav>
      </AuthPageLayout>
    );
  }

  return (
    <AuthPageLayout title="회원가입">
      <form onSubmit={submit} className="auth-form" noValidate>
        <label>
          이메일
          <input required type="email" inputMode="email" autoComplete="email" spellCheck={false} maxLength={320} value={email} onChange={(event) => setEmail(event.target.value)} />
        </label>
        <label>
          닉네임
          <input required autoComplete="nickname" maxLength={20} aria-describedby="nickname-help" value={nickname} onChange={(event) => setNickname(event.target.value)} />
        </label>
        <p className="field-help" id="nickname-help">한글, 영문, 숫자, 밑줄(_)로 2자에서 20자까지. 글과 댓글에 표시됩니다.</p>
        <label>
          비밀번호
          <input required type="password" autoComplete="new-password" maxLength={72} aria-describedby="password-help" value={password} onChange={(event) => setPassword(event.target.value)} />
        </label>
        <p className="field-help" id="password-help">{PASSWORD_RULE}</p>
        <label>
          비밀번호 확인
          <input required type="password" autoComplete="new-password" maxLength={72} value={passwordConfirm} onChange={(event) => setPasswordConfirm(event.target.value)} />
        </label>
        <div className="auth-consent">
          <input id="sign-up-agreed" type="checkbox" checked={agreed} onChange={(event) => setAgreed(event.target.checked)} />
          <label htmlFor="sign-up-agreed">만 14세 이상이며 이용약관과 개인정보 처리방침에 동의합니다.</label>
        </div>
        <p className="field-help">
          <Link to="/terms" target="_blank">이용약관 보기</Link> · <Link to="/privacy" target="_blank">개인정보 처리방침 보기</Link>
        </p>
        {error ? <p role="alert" className="form-error">{error}</p> : null}
        <button className="button button-primary" type="submit" disabled={submitting}>
          {submitting ? "가입 중..." : "가입하고 인증 메일 받기"}
        </button>
      </form>
      <nav className="auth-links" aria-label="계정">
        <Link to={`/login${next}`}>이미 계정이 있으면 로그인</Link>
      </nav>
    </AuthPageLayout>
  );
}
