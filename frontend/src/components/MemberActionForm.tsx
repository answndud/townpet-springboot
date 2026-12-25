import { useState } from "react";
import { adminModerationApi, ApiError, type MemberAction } from "../api/client";

const BUTTONS: { action: MemberAction; label: string; danger?: boolean }[] = [
  { action: "sanction", label: "계정 제재", danger: true },
  { action: "lift-sanction", label: "제재 해제" },
  { action: "hide-content", label: "콘텐츠 숨김" },
  { action: "restore-content", label: "콘텐츠 복구" },
];

function errorMessage(error: unknown, action: MemberAction) {
  if (error instanceof ApiError && error.status === 404) return "회원을 찾을 수 없습니다.";
  if (error instanceof ApiError && error.status === 409) {
    if (action === "sanction") return "운영자 계정은 제재할 수 없습니다.";
    if (action === "lift-sanction") return "제재 중인 회원이 아닙니다.";
  }
  return "회원 조치를 처리하지 못했습니다.";
}

export default function MemberActionForm({ onError, onNotice }: { onError: (message: string | null) => void; onNotice: (message: string | null) => void }) {
  const [memberId, setMemberId] = useState("");
  const [reason, setReason] = useState("");
  const [pending, setPending] = useState<MemberAction | null>(null);

  async function run(action: MemberAction) {
    if (!memberId.trim() || pending) return;
    setPending(action);
    onError(null);
    onNotice(null);
    try {
      await adminModerationApi.memberAction(action, memberId.trim(), reason.trim() || "운영자 판단");
      onNotice("회원 운영 조치를 완료했습니다.");
    } catch (error) {
      onError(errorMessage(error, action));
    } finally {
      setPending(null);
    }
  }

  return (
    <section className="form-box">
      <h2>회원 운영 조치</h2>
      <div className="board-form">
        <div className="field-pair">
          <label>회원 ID<input value={memberId} onChange={(e) => setMemberId(e.target.value)} /></label>
          <label>사유<input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={500} /></label>
        </div>
        <div className="post-actions post-actions-start">
          {BUTTONS.map(({ action, label, danger }) => (
            <button className={danger ? "button button-danger" : "button button-soft"} type="button" key={action} disabled={!memberId.trim() || Boolean(pending)} onClick={() => void run(action)}>{pending === action ? "처리 중..." : label}</button>
          ))}
        </div>
      </div>
    </section>
  );
}
