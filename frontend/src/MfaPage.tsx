import { QRCodeSVG } from "qrcode.react";
import { FormEvent, useEffect, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { ApiError, authApi } from "./api/client";

function safeNextPath(candidate: string | null) {
  return candidate?.startsWith("/") && !candidate.startsWith("//") ? candidate : "/admin";
}

export default function MfaPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [mode, setMode] = useState<"enroll" | "verify">(searchParams.get("mode") === "enroll" ? "enroll" : "verify");
  const nextPath = safeNextPath(searchParams.get("next"));
  const [enrollment, setEnrollment] = useState<{ secret: string; otpauthUri: string; expiresAt: string } | null>(null);
  const [code, setCode] = useState("");
  const [recoveryMode, setRecoveryMode] = useState(false);
  const [recoveryCodes, setRecoveryCodes] = useState<string[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (mode !== "enroll") return;
    let active = true;
    void authApi.startMfaEnrollment()
      .then((response) => { if (active) setEnrollment(response); })
      .catch((requestError) => {
        if (!active) return;
        if (requestError instanceof ApiError && requestError.status === 409) {
          setMode("verify");
          setError("이미 등록된 인증 앱이 있습니다. 그 앱의 코드나 복구 코드를 입력해 주세요. 새 휴대폰에 등록하려면 운영 문서 \"운영자가 로그인하지 못할 때\"의 \"인증 앱 다시 등록하기\"를 먼저 해야 합니다.");
        } else setError("등록을 시작하지 못했습니다. 새로고침해 주세요.");
      });
    return () => { active = false; };
  }, [mode]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      if (mode === "enroll") {
        const response = await authApi.confirmMfaEnrollment(code);
        setRecoveryCodes(response.recoveryCodes);
        setCode("");
      } else if (recoveryMode) {
        await authApi.useMfaRecoveryCode(code);
        navigate(nextPath, { replace: true });
      } else {
        await authApi.verifyMfa(code);
        navigate(nextPath, { replace: true });
      }
    } catch (requestError) {
      setError(
        requestError instanceof ApiError && requestError.status === 429
          ? "너무 여러 번 시도했습니다. 1분 뒤에 다시 시도해 주세요. 하루에 20번 틀리면 24시간 동안 막힙니다."
          : "코드가 맞지 않습니다. 새 코드로 다시 입력해 주세요.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  if (recoveryCodes) {
    return (
      <AuthPageLayout title="복구 코드 보관" description="인증 앱을 쓸 수 없을 때 필요합니다. 지금 한 번만 보여 드리니 안전한 곳에 적어 두세요.">
        <pre className="setup-code" aria-label="복구 코드">{recoveryCodes.join("\n")}</pre>
        <button className="button button-primary" type="button" onClick={() => navigate(nextPath, { replace: true })}>운영 콘솔로 이동</button>
      </AuthPageLayout>
    );
  }

  return (
    <AuthPageLayout title={mode === "enroll" ? "운영자 추가 인증 등록" : "운영자 추가 인증"}
      description={mode === "enroll" ? "인증 앱으로 QR 코드를 찍은 뒤, 앱에 나온 6자리 코드를 입력해 주세요." : recoveryMode ? "보관해 둔 복구 코드 하나를 입력해 주세요." : "인증 앱에 나온 6자리 코드를 입력해 주세요."}>
      {mode === "enroll" ? enrollment ? <div className="setup-code"><QRCodeSVG value={enrollment.otpauthUri} size={200} marginSize={4} title="인증 앱 등록 QR 코드" /><small>QR 코드를 찍을 수 없으면 앱에 이 키를 직접 넣어 주세요.</small><code>{enrollment.secret}</code></div> : error ? null : <p className="list-state" role="status">등록 정보를 준비하는 중...</p> : null}
      <form className="auth-form" onSubmit={submit}>
        <label>{recoveryMode ? "복구 코드" : "인증 코드"}<input required inputMode={recoveryMode ? "text" : "numeric"} autoComplete="one-time-code" value={code} onChange={(event) => setCode(event.target.value)} maxLength={recoveryMode ? 16 : 6} /></label>
        {error ? <p className="form-error" role="alert">{error}</p> : null}
        <button className="button button-primary" type="submit" disabled={submitting || (mode === "enroll" && !enrollment)}>{submitting ? "확인 중..." : "확인"}</button>
        {mode === "verify" ? <button className="button button-soft" type="button" onClick={() => { setRecoveryMode((value) => !value); setCode(""); setError(null); }}>{recoveryMode ? "인증 앱 코드 사용" : "복구 코드 사용"}</button> : null}
        {mode === "verify" && !searchParams.has("mode") ? <button className="button button-soft" type="button" onClick={() => { setMode("enroll"); setRecoveryMode(false); setCode(""); setError(null); }}>인증 앱을 아직 등록하지 않았습니다</button> : null}
      </form>
    </AuthPageLayout>
  );
}
