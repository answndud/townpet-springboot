import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { apiMutate, ApiError, type ContentKind } from "../api/client";
import { useAuth } from "../auth/AuthContext";

const TELLS_MEMBERS: ContentKind[] = ["GATHERING", "CARE_REQUEST", "VOLUNTEER"];

function failure(error: unknown) {
  if (error instanceof ApiError && error.problem.code === "CONTENT_IN_PROGRESS") return "돌보미가 정해진 글입니다. 돌봄을 먼저 취소하거나 완료한 뒤 지워 주세요.";
  if (error instanceof ApiError && error.status === 404) return "이미 지워졌거나 운영자가 내린 글입니다.";
  return "삭제하지 못했습니다. 잠시 후 다시 시도해 주세요.";
}

/** Lets the author delete a post in any state, because it may hold something they should not have written. */
export default function OwnPostDeleteButton({ kind, id, path, authorMemberId, onRemoved, onError }: { kind: ContentKind; id: string; path: string; authorMemberId: string; onRemoved: () => void; onError: (message: string | null) => void }) {
  const navigate = useNavigate();
  const { member } = useAuth();
  const [pending, setPending] = useState(false);
  // A hospital review has its own button, because it is erased and not kept.
  if (kind === "HOSPITAL_REVIEW" || member?.role !== "MEMBER" || member.id !== authorMemberId) return null;

  async function remove() {
    const note = TELLS_MEMBERS.includes(kind) ? " 신청하거나 참여한 사람에게 알림이 갑니다." : "";
    if (pending || !window.confirm(`이 글을 삭제할까요? 되돌릴 수 없습니다.${note}`)) return;
    setPending(true);
    onError(null);
    try {
      await apiMutate(`/api/v1/contents/${kind}/${encodeURIComponent(id)}`, { method: "DELETE" });
      onRemoved();
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) navigate(`/login?next=${path}`, { replace: true });
      else onError(failure(error));
    } finally {
      setPending(false);
    }
  }

  return <button className="danger" type="button" disabled={pending} onClick={() => void remove()}>{pending ? "삭제 중..." : "삭제"}</button>;
}
