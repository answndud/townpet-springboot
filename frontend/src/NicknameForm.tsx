import { useState, type FormEvent } from "react";
import { memberApi, type Member } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import { NICKNAME, NICKNAME_RULE, nicknameError } from "./utils/nickname";

export default function NicknameForm({ member }: { member: Member }) {
  const { updateMember } = useAuth();
  const [nickname, setNickname] = useState(member.nickname);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const name = nickname.trim().normalize("NFC");
    if (!NICKNAME.test(name)) { setError(NICKNAME_RULE); return; }
    setSaving(true); setSaved(false); setError(null);
    try {
      const changed = await memberApi.changeNickname(name);
      updateMember({ ...member, nickname: changed.nickname });
      setNickname(changed.nickname); setSaved(true);
    } catch (requestError) {
      setError(nicknameError(requestError) ?? "닉네임을 바꾸지 못했습니다. 잠시 후 다시 시도해 주세요.");
    } finally { setSaving(false); }
  }

  return (
    <form className="inline-form" aria-label="닉네임" onSubmit={submit}>
      <label>닉네임<input maxLength={20} value={nickname} onChange={(event) => { setNickname(event.target.value); setSaved(false); }} /></label>
      <p className="field-help">30일에 한 번 바꿀 수 있습니다. 이미 쓴 글과 댓글의 이름도 함께 바뀝니다.</p>
      {error ? <p className="form-error" role="alert">{error}</p> : null}
      {saved ? <p className="action-notice start" role="status">닉네임을 바꿨습니다.</p> : null}
      <button className="button button-primary" type="submit" disabled={saving || !nickname.trim() || nickname.trim() === member.nickname}>{saving ? "바꾸는 중..." : "닉네임 변경"}</button>
    </form>
  );
}
