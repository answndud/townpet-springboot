import { PasswordInput } from "./components/Fields";
import { FormEvent, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi } from "./api/client";
import { missingField } from "./utils/missingField";
import { rememberNext, takeNext } from "./utils/nextPath";
import { PASSWORD, PASSWORD_ERROR, PASSWORD_RULE } from "./utils/password";

export default function PasswordResetPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { state } = useLocation();
  const [email, setEmail] = useState<string>(state?.email ?? "");
  const token = searchParams.get("token") ?? "";
  // The link in the email opens the second step; the request form comes back if the link has expired.
  const [linked, setLinked] = useState(Boolean(token));
  const [password, setPassword] = useState("");
  const [passwordConfirm, setPasswordConfirm] = useState("");
  const [requesting, setRequesting] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [requestSent, setRequestSent] = useState(false);
  const [resetComplete, setResetComplete] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function requestReset(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setRequestSent(false);
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    setRequesting(true);
    setError(null);
    try {
      await authApi.requestPasswordReset(email);
      rememberNext(searchParams.get("next"));
      setRequestSent(true);
    } catch (requestError) {
      const code = requestError instanceof ApiError ? requestError.problem.code : null;
      setError(code === "ACCOUNT_MAIL_LIMIT"
        ? "한 시간에 3번까지 요청할 수 있어 메일을 더 보내지 않았습니다. 이미 받은 메일과 스팸함을 확인해 주세요."
        : code === "ACCOUNT_MAIL_DAILY_LIMIT" ? "지금 쓰는 인터넷에서 오늘 요청할 수 있는 메일을 모두 요청했습니다. 내일 다시 요청해 주세요."
        : "재설정 메일을 요청하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setRequesting(false);
    }
  }

  async function confirmReset(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setResetComplete(false);
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    setError(null);
    if (!PASSWORD.test(password)) {
      setError(PASSWORD_ERROR);
      return;
    }
    if (password !== passwordConfirm) {
      setError("새 비밀번호가 일치하지 않습니다.");
      return;
    }

    setConfirming(true);
    try {
      const { signedIn } = await authApi.confirmPasswordReset(token, password);
      if (signedIn) { navigate(takeNext() ?? "/profile", { replace: true }); return; }
      setResetComplete(true);
      setPassword("");
      setPasswordConfirm("");
    } catch (requestError) {
      const code = requestError instanceof ApiError ? requestError.problem.code : null;
      if (code === "ACCOUNT_LINK_EXPIRED") setLinked(false);
      setError(code === "ACCOUNT_LINK_EXPIRED" ? "링크가 만료되었거나 이미 사용되었습니다. 메일을 다시 받아 주세요."
        : code === "PASSWORD_NOT_ALLOWED" ? PASSWORD_ERROR
          : "비밀번호를 재설정하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally {
      setConfirming(false);
    }
  }

  return (
    <AuthPageLayout title="비밀번호 재설정">
      <div className="auth-steps">
        {error ? <p role="alert" className="form-error">{error}</p> : null}
        {resetComplete ? (
          <p className="action-notice start" role="status">비밀번호가 재설정되었습니다. <Link to="/login">로그인으로 이동</Link></p>
        ) : linked ? (
          <form noValidate onSubmit={confirmReset} className="auth-form auth-step">
            <p>{PASSWORD_RULE}</p>
            <PasswordInput label="새 비밀번호" required maxLength={72} autoComplete="new-password" value={password} onChange={(event) => setPassword(event.target.value)} />
            <PasswordInput label="새 비밀번호 확인" required maxLength={72} autoComplete="new-password" value={passwordConfirm} onChange={(event) => setPasswordConfirm(event.target.value)} />
            <button type="submit" className="button button-primary" disabled={confirming}>{confirming ? "재설정 중..." : "재설정하고 로그인"}</button>
          </form>
        ) : (
          <form noValidate onSubmit={requestReset} className="auth-form auth-step">
            <label>이메일<input required type="email" inputMode="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} /></label>
            {requestSent ? <p className="action-notice start" role="status">계정이 있으면 재설정 메일을 보냅니다. 메일에 있는 링크를 눌러 주세요.</p> : null}
            <button type="submit" className="button button-primary" disabled={requesting}>{requesting ? "요청 중..." : "재설정 메일 요청"}</button>
          </form>
        )}
      </div>
    </AuthPageLayout>
  );
}
