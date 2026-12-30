import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import AuthPageLayout from "./AuthPageLayout";
import { notificationApi } from "./api/client";

/** Mail scanners open links, so the page waits for a click before it turns anything off. */
export default function UnsubscribePage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get("token");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [failed, setFailed] = useState(false);

  async function turnOff() {
    if (!token) return;
    setBusy(true); setFailed(false);
    try {
      await notificationApi.turnOffEmails(token);
      setDone(true);
    } catch {
      setFailed(true);
    } finally { setBusy(false); }
  }

  return (
    <AuthPageLayout title="메일 알림 끄기" description={done ? undefined : token ? "아래 버튼을 누르면 알림 메일을 더 보내지 않습니다." : "주소가 올바르지 않습니다. 프로필에서 메일 알림을 끌 수 있습니다."}>
      {done ? <p className="action-notice start" role="status">메일 알림을 껐습니다. 프로필에서 다시 켤 수 있습니다.</p> : null}
      {failed ? <p className="form-error" role="alert">메일 알림을 끄지 못했습니다. 잠시 후 다시 시도해 주세요.</p> : null}
      {token && !done ? <button className="button button-primary" type="button" disabled={busy} onClick={() => void turnOff()}>{busy ? "끄는 중..." : "메일 알림 끄기"}</button> : null}
      <nav className="auth-links" aria-label="계정"><Link to="/profile">내 프로필</Link></nav>
    </AuthPageLayout>
  );
}
