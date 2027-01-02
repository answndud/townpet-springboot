import { PasswordInput } from "./components/Fields";
import { useState, type FormEvent } from "react";
import { ApiError, authApi } from "./api/client";
import { missingField } from "./utils/missingField";
import { PASSWORD, PASSWORD_ERROR, PASSWORD_RULE } from "./utils/password";

const EMPTY = { current: "", next: "", confirm: "", code: "" };
const MODERATOR_RULE = "16자 이상으로 정해 주세요.";

function failureMessage(error: unknown, moderator: boolean) {
  if (error instanceof ApiError) {
    if (error.problem.code === "PASSWORD_MISMATCH") return "현재 비밀번호가 맞지 않습니다.";
    if (error.problem.code === "ACCOUNT_PROTECTED") return "예시용 계정은 비밀번호를 바꿀 수 없습니다.";
    if (error.problem.code === "MFA_CODE_INVALID") return "인증 코드가 맞지 않습니다. 이미 쓴 코드는 다시 쓸 수 없으니 새 코드를 입력해 주세요.";
    if (error.status === 400) return moderator ? `쓸 수 없는 비밀번호입니다. ${MODERATOR_RULE}` : PASSWORD_ERROR;
    if (moderator && (error.status === 401 || error.status === 403)) return "운영자 인증이 끝났습니다. 다시 로그인해 주세요.";
    if (error.status === 429) return "시도가 많습니다. 잠시 후 다시 시도해 주세요.";
  }
  return "비밀번호를 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.";
}

/** A moderator also needs a code from the authenticator app. */
export default function PasswordForm({ moderator = false }: { moderator?: boolean }) {
  const [form, setForm] = useState(EMPTY);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function change(changes: Partial<typeof EMPTY>) {
    setForm((current) => ({ ...current, ...changes }));
    setSaved(false);
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSaved(false);
    const missing = missingField(event.currentTarget);
    if (missing) { setError(missing); return; }
    if (moderator ? form.next.length < 16 : !PASSWORD.test(form.next)) { setError(moderator ? `새 비밀번호를 ${MODERATOR_RULE}` : PASSWORD_ERROR); return; }
    if (form.next !== form.confirm) { setError("새 비밀번호가 서로 다릅니다."); return; }
    if (moderator && !/^\d{6}$/.test(form.code)) { setError("인증 앱에 나온 숫자 6자리를 입력해 주세요."); return; }
    setSaving(true); setError(null);
    try {
      await (moderator ? authApi.changeModeratorPassword(form.current, form.next, form.code) : authApi.changePassword(form.current, form.next));
      setForm(EMPTY); setSaved(true);
    } catch (requestError) {
      setError(failureMessage(requestError, moderator));
    } finally { setSaving(false); }
  }

  return (
    <form className="board-form" aria-label="비밀번호 변경" onSubmit={submit} noValidate>
      <PasswordInput label="현재 비밀번호" required autoComplete="current-password" maxLength={72} value={form.current} onChange={(event) => change({ current: event.target.value })} />
      <PasswordInput label="새 비밀번호" required autoComplete="new-password" maxLength={72} aria-describedby="new-password-help" value={form.next} onChange={(event) => change({ next: event.target.value })} />
      <p className="field-help" id="new-password-help">{moderator ? MODERATOR_RULE : PASSWORD_RULE} 바꾸면 다른 기기에서는 로그아웃됩니다.</p>
      <PasswordInput label="새 비밀번호 확인" required autoComplete="new-password" maxLength={72} value={form.confirm} onChange={(event) => change({ confirm: event.target.value })} />
      {moderator ? <label>인증 앱 코드<input required inputMode="numeric" autoComplete="one-time-code" maxLength={6} value={form.code} onChange={(event) => change({ code: event.target.value })} /></label> : null}
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      {saved ? <p className="action-notice start" role="status">비밀번호를 바꿨습니다.</p> : null}
      <div className="post-actions post-actions-start"><button className="button button-primary" type="submit" disabled={saving}>{saving ? "바꾸는 중..." : "비밀번호 변경"}</button></div>
    </form>
  );
}
