import { FormEvent, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi } from "./api/client";
import { formatDateTimeLong } from "./utils/date";
import { missingField } from "./utils/missingField";
import { internalPath, useNextQuery } from "./utils/nextPath";

const DEMO_EMAIL = import.meta.env.VITE_DEMO_EMAIL;
const DEMO_PASSWORD = import.meta.env.VITE_DEMO_PASSWORD;
const DEMO_DATA_ENABLED = import.meta.env.VITE_DEMO_DATA_ENABLED === "true";

function safeNextPath(candidate: string | null, role: "MEMBER" | "MODERATOR") {
  const path = internalPath(candidate);
  if (role === "MEMBER" && path?.startsWith("/admin")) return "/profile";
  return path ?? (role === "MODERATOR" ? "/admin" : "/profile");
}

export default function LoginPage() {
  const navigate = useNavigate();
  const { state } = useLocation();
  const [searchParams] = useSearchParams();
  const next = useNextQuery();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [capsLockOn, setCapsLockOn] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [suspended, setSuspended] = useState(false);
  const [rejected, setRejected] = useState(false);
  const [unverified, setUnverified] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setRejected(false);
    setUnverified(false);
    setSuspended(false);
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    setSubmitting(true);
    setError(null);
    try {
      const session = await authApi.login(email, password);
      const nextPath = safeNextPath(searchParams.get("next"), session.role);
      if (session.role === "MODERATOR" && session.mfaRequired) {
        const mode = session.mfaEnrolled ? "verify" : "enroll";
        navigate(`/admin/mfa?mode=${mode}&next=${encodeURIComponent(nextPath)}`);
      } else {
        navigate(nextPath, { replace: true });
      }
    } catch (requestError) {
      if (requestError instanceof ApiError && requestError.problem.code === "ACCOUNT_SUSPENDED") {
        setSuspended(true);
        const { suspendedUntil, suspensionReason } = requestError.problem;
        setError(`이용이 정지된 계정입니다. 기간: ${suspendedUntil ? `${formatDateTimeLong(suspendedUntil)}까지` : "영구"}.${suspensionReason ? ` 사유: ${suspensionReason}` : ""}`);
        return;
      }
      if (requestError instanceof ApiError && requestError.problem.code === "EMAIL_NOT_VERIFIED") {
        setUnverified(true);
        setError("비밀번호는 맞지만 아직 이메일을 인증하지 않았습니다. 가입할 때 받은 메일의 링크를 눌러 주세요.");
        return;
      }
      setRejected(requestError instanceof ApiError && requestError.status === 401);
      setError(
        requestError instanceof ApiError && requestError.status === 401
          ? "이메일이나 비밀번호가 맞지 않습니다."
          : requestError instanceof ApiError && requestError.status === 429
          ? "로그인을 너무 여러 번 시도했습니다. 5분 뒤에 다시 시도해 주세요."
          : "로그인하지 못했습니다. 잠시 후 다시 시도해 주세요.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  function fillDemoCredential() {
    if (!DEMO_EMAIL || !DEMO_PASSWORD) return;
    setEmail(DEMO_EMAIL);
    setPassword(DEMO_PASSWORD);
    setError(null);
  }

  return (
    <AuthPageLayout
      title="로그인"
    >
      {state?.accountDeleted ? <p className="action-notice" role="status">탈퇴했습니다. 그동안 이용해 주셔서 고맙습니다.</p> : null}
      <form onSubmit={submit} className="auth-form" noValidate>
        <label>
          이메일
          <input
            data-testid="login-email"
            required
            type="email"
            inputMode="email"
            autoComplete="email"
            spellCheck={false}
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            aria-invalid={rejected}
          />
        </label>
        <div className="field-heading">
          <span>비밀번호</span>
          <Link to={`/password/reset${next}`} state={{ email: email.trim() }}>비밀번호 재설정</Link>
        </div>
        <div className="password-field">
          <input
            data-testid="login-password"
            required
            type={showPassword ? "text" : "password"}
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            onKeyUp={(event) => setCapsLockOn(event.getModifierState("CapsLock"))}
            onBlur={() => setCapsLockOn(false)}
            aria-label="비밀번호"
            aria-invalid={rejected}
          />
          <button
            type="button"
            className="button button-soft password-toggle"
            onClick={() => setShowPassword((visible) => !visible)}
            aria-pressed={showPassword}
          >
            {showPassword ? "숨기기" : "표시"}
          </button>
        </div>
        {capsLockOn ? (
          <p className="field-help" role="status" aria-live="polite">
            Caps Lock이 켜져 있습니다.
          </p>
        ) : null}
        <p className="field-help">14일 안에 다시 오면 로그인이 유지됩니다. 함께 쓰는 기기에서는 끝나고 로그아웃해 주세요.</p>
        {error ? (
          <p role="alert" className="form-error" aria-live="polite">
            {error}
            {unverified ? <> <Link to={`/verify-email?email=${encodeURIComponent(email.trim())}`}>인증 메일 다시 받기</Link></> : null}
            {suspended ? <> <Link to="/rules">운영 원칙</Link>을 확인하고, 동의하지 않으면 <Link to="/contact">문의하기</Link>로 알려 주세요.</> : null}
          </p>
        ) : null}
        <button
          data-testid="login-submit"
          className="button button-primary"
          type="submit"
          disabled={submitting}
        >
          {submitting ? "로그인 중..." : "이메일로 로그인"}
        </button>
      </form>

      {DEMO_DATA_ENABLED && DEMO_EMAIL && DEMO_PASSWORD ? (
        <aside className="demo-credential" aria-label="체험용 계정">
          <div>
            <strong>체험용 계정</strong>
            <p>둘러보기용 계정입니다. 작성한 내용은 지워질 수 있습니다.</p>
          </div>
          <code>{DEMO_EMAIL}</code>
          <code>{DEMO_PASSWORD}</code>
          <button type="button" className="button button-soft" onClick={fillDemoCredential}>
            체험용 계정 입력
          </button>
        </aside>
      ) : null}

      <nav className="auth-form" aria-label="계정 만들기">
        <Link className="button button-soft" to={`/signup${next}`}>회원가입</Link>
      </nav>
    </AuthPageLayout>
  );
}
