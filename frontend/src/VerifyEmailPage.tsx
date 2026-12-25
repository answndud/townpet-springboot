import { FormEvent, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi } from "./api/client";

export default function VerifyEmailPage() {
  const [searchParams] = useSearchParams();
  const [email, setEmail] = useState(() => searchParams.get("email") ?? "");
  const [token, setToken] = useState(() => searchParams.get("token") ?? "");
  // A link from the email only needs confirming; the request form comes back if that fails.
  const [linked, setLinked] = useState(() => searchParams.has("token"));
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
    } catch {
      setError("인증 메일을 요청하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setRequesting(false);
    }
  }

  async function confirmVerification(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setConfirming(true);
    setVerified(false);
    setError(null);
    try {
      await authApi.confirmEmailVerification(token);
      setVerified(true);
    } catch (requestError) {
      setLinked(false);
      setError(
        requestError instanceof ApiError && requestError.status === 400
          ? "인증 토큰이 만료되었거나 이미 사용되었습니다."
          : "이메일 인증을 완료하지 못했습니다.",
      );
    } finally {
      setConfirming(false);
    }
  }

  return (
    <AuthPageLayout
      title="이메일 인증"
      description={verified ? undefined : linked ? "아래 버튼을 누르면 인증이 끝납니다." : "이메일을 인증해야 로그인할 수 있습니다."}
    >
      <div className="auth-steps">
        {linked ? null : <form onSubmit={requestVerification} className="auth-form auth-step">
          <div>
            <h2>1. 인증 메일 받기</h2>
          </div>
          <label>
            이메일
            <input
              required
              type="email"
              inputMode="email"
              autoComplete="email"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
            />
          </label>
          {requestSent ? (
            <div className="action-notice start" role="status" aria-live="polite">
              <p>계정이 있으면 인증 메일을 보냅니다.</p>
            </div>
          ) : null}
          <button
            type="submit"
            className="button button-soft"
            disabled={requesting || !email.trim()}
          >
            {requesting ? "요청 중..." : "인증 메일 요청"}
          </button>
        </form>}

        <form onSubmit={confirmVerification} className="auth-form auth-step">
          {linked ? null : <><div>
            <h2>2. 인증 토큰 확인</h2>
          </div>
          <label>
            인증 토큰
            <input
              required
              minLength={32}
              maxLength={128}
              value={token}
              onChange={(event) => setToken(event.target.value)}
              autoComplete="off"
            />
          </label></>}
          {error ? (
            <p role="alert" className="form-error" aria-live="polite">
              {error}
            </p>
          ) : null}
          {verified ? (
            <p className="action-notice start" role="status" aria-live="polite">
              이메일 인증이 완료되었습니다. <Link to="/login">로그인으로 이동</Link>
            </p>
          ) : null}
          {verified ? null : <button
            type="submit"
            className="button button-primary"
            disabled={confirming || !token.trim()}
          >
            {confirming ? "확인 중..." : "이메일 인증 완료"}
          </button>}
        </form>
      </div>
    </AuthPageLayout>
  );
}
