import { PasswordInput } from "./components/Fields";
import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi } from "./api/client";
import { takeNext } from "./utils/nextPath";

export default function VerifyEmailPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [email, setEmail] = useState(() => searchParams.get("email") ?? "");
  const token = searchParams.get("token") ?? "";
  // The link in the email only needs confirming; the request form comes back if that fails.
  const [linked, setLinked] = useState(Boolean(token));
  // The browser that signed up needs no password, so the page tries without one first.
  const [opening, setOpening] = useState(Boolean(token));
  const openedToken = useRef("");
  const [password, setPassword] = useState("");
  const [requesting, setRequesting] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [requestSent, setRequestSent] = useState(false);
  const [verified, setVerified] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function requestVerification(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setRequesting(true);
    setRequestSent(false);
    setError(null);
    try {
      await authApi.requestEmailVerification(email);
      setRequestSent(true);
    } catch (requestError) {
      const code = requestError instanceof ApiError ? requestError.problem.code : null;
      setError(code === "ACCOUNT_MAIL_LIMIT"
        ? "한 시간에 3번까지 요청할 수 있어 메일을 더 보내지 않았습니다. 이미 받은 메일과 스팸함을 확인해 주세요."
        : code === "ACCOUNT_MAIL_DAILY_LIMIT" ? "지금 쓰는 인터넷에서 오늘 요청할 수 있는 메일을 모두 요청했습니다. 내일 다시 요청해 주세요."
        : code === "SIGN_UP_MAIL_LIMIT" ? "오늘 보낼 수 있는 인증 메일을 거의 다 보냈습니다. 내일 다시 요청해 주세요."
        : "인증 메일을 요청하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setRequesting(false);
    }
  }

  const confirmVerification = useCallback(async (givenPassword?: string) => {
    setConfirming(true);
    setVerified(false);
    setError(null);
    try {
      const { signedIn } = await authApi.confirmEmailVerification(token, givenPassword);
      if (signedIn) { navigate(takeNext() ?? "/profile", { replace: true }); return; }
      setVerified(true);
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.problem.code === "PASSWORD_REQUIRED") return;
      const wrong = requestError instanceof ApiError && requestError.problem.code === "PASSWORD_MISMATCH";
      const expired = !wrong && requestError instanceof ApiError && requestError.status === 400;
      if (expired) setLinked(false);
      setError(wrong
        ? "비밀번호가 맞지 않습니다. 마지막으로 가입할 때 정한 비밀번호를 넣어 주세요."
        : requestError instanceof ApiError && requestError.status === 429
        ? "비밀번호를 여러 번 확인했습니다. 한 시간 뒤에 다시 시도하거나, 같은 이메일로 다시 가입해 주세요."
        : expired
        ? "링크가 만료되었거나 이미 사용되었습니다. 이미 인증했다면 로그인하면 되고, 아니면 메일을 다시 받아 주세요."
        : "이메일 인증을 완료하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setConfirming(false);
      setOpening(false);
    }
  }, [navigate, token]);

  useEffect(() => {
    // The link works once, and React may run an effect twice.
    if (!token || openedToken.current === token) return;
    openedToken.current = token;
    void confirmVerification();
  }, [confirmVerification, token]);

  return (
    <AuthPageLayout
      title="이메일 인증"
      description={verified || opening ? undefined : linked ? "가입할 때와 다른 기기나 브라우저입니다. 비밀번호를 한 번 넣으면 바로 로그인됩니다." : "이메일을 인증해야 로그인할 수 있습니다."}
    >
      <div className="auth-steps">
        {error ? <p role="alert" className="form-error">{error}</p> : null}
        {verified ? (
          <p className="action-notice start" role="status">이메일 인증이 완료되었습니다. <Link to="/login">로그인으로 이동</Link></p>
        ) : opening ? (
          <p role="status">이메일을 확인하는 중입니다.</p>
        ) : linked ? (
          <form onSubmit={(event) => { event.preventDefault(); void confirmVerification(password); }} className="auth-form auth-step">
            <PasswordInput label="비밀번호" required autoComplete="current-password" maxLength={72} value={password} onChange={(event) => setPassword(event.target.value)} />
            <p>비밀번호를 잊었다면 같은 이메일로 <Link to="/signup">다시 가입</Link>해 주세요. 가입한 적이 없다면 이 화면을 닫으세요.</p>
            <button type="submit" className="button button-primary" disabled={confirming || !password}>{confirming ? "확인 중..." : "인증하고 로그인"}</button>
          </form>
        ) : (
          <form onSubmit={requestVerification} className="auth-form auth-step">
            <label>이메일<input required type="email" inputMode="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} /></label>
            {requestSent ? <p className="action-notice start" role="status">계정이 있으면 인증 메일을 보냅니다. 메일에 있는 링크를 눌러 주세요.</p> : null}
            <button type="submit" className="button button-primary" disabled={requesting || !email.trim()}>{requesting ? "요청 중..." : "인증 메일 요청"}</button>
          </form>
        )}
      </div>
    </AuthPageLayout>
  );
}
