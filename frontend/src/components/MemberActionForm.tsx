import { useState } from "react";
import { adminModerationApi } from "../api/admin";
import { ApiError, type MemberAction } from "../api/client";

const BUTTONS: { action: MemberAction; label: string; danger?: boolean }[] = [
  { action: "warn", label: "경고" },
  { action: "sanction", label: "이용 정지", danger: true },
  { action: "lift-sanction", label: "정지 해제" },
  { action: "reset-nickname", label: "닉네임 초기화" },
  { action: "reset-bio", label: "소개 초기화" },
  { action: "hide-content", label: "글·댓글 모두 숨기기" },
  { action: "restore-content", label: "숨긴 글·댓글 되살리기" },
];
const PERIODS = [["3", "3일"], ["7", "7일"], ["30", "30일"], ["90", "90일"], ["", "영구"]] as const;

function errorMessage(error: unknown, action: MemberAction) {
  if (error instanceof ApiError && error.status === 404) return "회원을 찾을 수 없습니다.";
  if (error instanceof ApiError && error.status === 409) {
    if (action === "lift-sanction") return "정지 중인 회원이 아닙니다.";
    return "운영자 계정에는 할 수 없습니다.";
  }
  return "회원 조치를 처리하지 못했습니다.";
}

/** Someone who left can only have their posts taken down. Without a member the operator types the id, as on the review queues. */
export default function MemberActionForm({ member, suspended, left = false, onDone, onError, onNotice }: { member?: string; suspended: boolean; left?: boolean; onDone?: () => void; onError: (message: string | null) => void; onNotice: (message: string | null) => void }) {
  const [typedId, setTypedId] = useState("");
  const [reason, setReason] = useState("");
  const [days, setDays] = useState("7");
  const [hidePosts, setHidePosts] = useState(false);
  const [pending, setPending] = useState<MemberAction | null>(null);
  const memberId = member ?? typedId.trim();

  async function run(action: MemberAction) {
    if (!memberId || !reason.trim() || pending) return;
    const question = action === "hide-content" ? "이 회원의 글과 댓글을 모두 숨길까요?"
      : action === "sanction" && (!days || hidePosts) ? `이 회원을 ${days ? `${days}일 동안` : "영구"} 정지${hidePosts ? "하고 글과 댓글을 모두 숨길까요?" : "할까요?"}` : null;
    if (question && !window.confirm(question)) return;
    setPending(action);
    onError(null);
    onNotice(null);
    try {
      await adminModerationApi.memberAction(action, memberId, reason.trim(), action === "sanction" && days ? Number(days) : undefined);
      if (action === "sanction" && hidePosts) {
        try { await adminModerationApi.memberAction("hide-content", memberId, reason.trim()); }
        catch { onError("이용은 정지했지만 글과 댓글을 숨기지 못했습니다. \"글·댓글 모두 숨기기\"를 눌러 주세요."); onDone?.(); return; }
      }
      onNotice("회원 운영 조치를 완료했습니다.");
      onDone?.();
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
        {member ? null : <label>회원 ID<input value={typedId} onChange={(e) => setTypedId(e.target.value)} /></label>}
        <div className="field-pair">
          <label>사유<input value={reason} onChange={(e) => setReason(e.target.value)} maxLength={300} /></label>
          {left ? null : <label>정지 기간<select value={days} onChange={(e) => setDays(e.target.value)}>{PERIODS.map(([value, label]) => <option key={label} value={value}>{label}</option>)}</select></label>}
        </div>
        {left ? <p className="field-help">탈퇴한 회원입니다. 남은 글과 댓글을 숨기거나 되살릴 수 있습니다.</p> : <>
          <label className="check-line"><input type="checkbox" checked={hidePosts} onChange={(e) => setHidePosts(e.target.checked)} />정지할 때 쓴 글과 댓글도 모두 숨기기</label>
          <p className="field-help">사유는 알림과 로그인 화면으로 그 회원에게 그대로 보입니다. 닉네임을 초기화하면 임시 이름으로 바뀌고, 회원이 바로 다시 정할 수 있습니다.</p>
        </>}
        <div className="post-actions post-actions-start">
          {BUTTONS.filter(({ action }) => left ? action.endsWith("-content") : suspended || action !== "lift-sanction").map(({ action, label, danger }) => (
            <button className={danger ? "button button-danger" : "button button-soft"} type="button" key={action} disabled={!memberId || !reason.trim() || Boolean(pending)} onClick={() => void run(action)}>{pending === action ? "처리 중..." : label}</button>
          ))}
        </div>
      </div>
    </section>
  );
}
