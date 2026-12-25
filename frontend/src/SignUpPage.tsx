import { FormEvent, useState } from "react";
import { Link } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi } from "./api/client";

const NICKNAME = /^[가-힣A-Za-z0-9_]{2,20}$/;
// The same rule as PasswordPolicy on the server.
const PASSWORD = /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z0-9])(?!.*(.)\1{3,}).{10,72}$/;

function failureMessage(error: unknown) {
  if (error instanceof ApiError) {
    if (error.problem.code === "NICKNAME_TAKEN") return "이미 쓰고 있는 닉네임입니다. 다른 닉네임을 입력해 주세요.";
    if (error.problem.code === "NICKNAME_NOT_ALLOWED") return "쓸 수 없는 닉네임입니다. 다른 닉네임을 입력해 주세요.";
    if (error.status === 429) return "가입 시도가 많습니다. 잠시 후 다시 시도해 주세요.";
    if (error.status === 400) return "입력한 내용을 확인해 주세요. 이메일 주소와 비밀번호 조건이 맞아야 합니다.";
  }
  return "가입하지 못했습니다. 잠시 후 다시 시도해 주세요.";
}

export default function SignUpPage() {
  const [email, setEmail] = useState("");
  const [nickname, setNickname] = useState("");
  const [password, setPassword] = useState("");
  const [passwordConfirm, setPasswordConfirm] = useState("");
  const [agreed, setAgreed] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const name = nickname.trim().normalize("NFC");
    if (!NICKNAME.test(name)) return setError("닉네임은 한글, 영문, 숫자, 밑줄(_)로 2자에서 20자까지 쓸 수 있습니다.");
    if (!PASSWORD.test(password)) return setError("비밀번호 조건을 확인해 주세요. 같은 글자를 네 번 이상 이어서 쓸 수도 없습니다.");
    if (password !== passwordConfirm) return setError("비밀번호가 서로 다릅니다.");
    if (!agreed) return setError("이용약관과 개인정보 처리방침에 동의해 주세요.");
    setSubmitting(true);
    setError(null);
    try {
      await authApi.register({ email: email.trim(), password, nickname: name, agreed });
      setSentTo(email.trim());
    } catch (requestError) {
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
          <p>이 주소로 보낸 메일의 링크를 누르면 가입이 끝납니다. 링크는 1시간 동안 쓸 수 있습니다.</p>
          <p>메일이 오지 않으면 스팸함을 확인해 주세요. 이미 가입한 이메일에는 메일을 보내지 않습니다.</p>
        </div>
        <nav className="auth-links" aria-label="가입 다음 단계">
          <Link to={`/verify-email?email=${encodeURIComponent(sentTo)}`}>인증 메일 다시 받기</Link>
          <Link to="/login">로그인</Link>
        </nav>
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
        <p className="field-help" id="password-help">10자 이상으로 영문 대문자와 소문자, 숫자, 특수문자를 모두 넣어 주세요.</p>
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
        <button className="button button-primary" type="submit" disabled={submitting || !email.trim() || !nickname.trim() || !password || !passwordConfirm}>
          {submitting ? "가입 중..." : "가입하고 인증 메일 받기"}
        </button>
      </form>
      <nav className="auth-links" aria-label="계정">
        <Link to="/login">이미 계정이 있으면 로그인</Link>
      </nav>
    </AuthPageLayout>
  );
}
