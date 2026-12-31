import { useState, type FormEvent } from "react";
import { ApiError, notificationApi, type NotificationEmails } from "./api/client";
import { useAbortableRequest } from "./hooks/useAbortableRequest";

const CHOICES: Array<[keyof NotificationEmails, string]> = [
  ["sightings", "찾습니다 글의 목격 제보"],
  ["comments", "내 글의 댓글과 내 댓글의 답글"],
  ["applications", "모임·돌봄·봉사 신청과 거래 약속 소식"],
];

export default function NotificationEmailForm() {
  const { data, error: loadError, retry } = useAbortableRequest<NotificationEmails & { email: string }>((signal) => notificationApi.emails(signal), []);
  const [changes, setChanges] = useState<Partial<NotificationEmails>>({});
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (loadError) return <p className="form-error" role="alert">메일 알림 설정을 불러오지 못했습니다. <button className="button button-soft" type="button" onClick={retry}>다시 시도</button></p>;
  if (!data) return <p role="status">불러오는 중...</p>;
  const { email, ...stored } = data;
  const choice = { ...stored, ...changes };

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSaving(true); setSaved(false); setError(null);
    try {
      setChanges(await notificationApi.saveEmails(choice));
      setSaved(true);
    } catch (requestError) {
      setError(requestError instanceof ApiError && requestError.problem.code === "ACCOUNT_PROTECTED"
        ? "예시용 계정은 메일을 받을 수 없습니다."
        : "메일 알림을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally { setSaving(false); }
  }

  return (
    <form className="check-form" aria-label="메일 알림" onSubmit={submit}>
      <p>가입한 이메일: <strong>{email}</strong></p>
      <p>고른 소식을 이 주소로도 보내 드립니다. 하루에 보내는 수가 정해져 있어 일부는 사이트 알림에만 남을 수 있습니다.</p>
      {CHOICES.map(([key, label]) => (
        <label key={key}><input type="checkbox" checked={choice[key]} onChange={(event) => { setChanges({ ...changes, [key]: event.target.checked }); setSaved(false); }} /> {label}</label>
      ))}
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      {saved ? <p className="action-notice start" role="status">메일 알림을 저장했습니다.</p> : null}
      <button className="button button-primary" type="submit" disabled={saving}>{saving ? "저장 중..." : "메일 알림 저장"}</button>
    </form>
  );
}
