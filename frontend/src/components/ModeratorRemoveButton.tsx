import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { adminModerationApi } from "../api/admin";
import { ApiError, type ContentKind } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import { askEraseReason, askHideReason, OPEN_REPORT } from "../utils/hideReason";

/** Lets a moderator hide a post, which the hidden posts page can undo, or erase it for good. */
export default function ModeratorRemoveButton({ kind, id, path, className, onRemoved }: { kind: ContentKind; id: string; path: string; className: string; onRemoved: () => void }) {
  const navigate = useNavigate();
  const { member } = useAuth();
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState<string | null>(null);
  if (member?.role !== "MODERATOR") return null;

  async function remove(erase: boolean) {
    const what = kind === "SIGHTING" ? "제보를" : "글을";
    const reason = pending ? null : erase ? askEraseReason(what) : askHideReason(what);
    if (!reason) return;
    setPending(true);
    setFailed(null);
    try {
      if (erase) await adminModerationApi.erase(kind, id, reason);
      else await adminModerationApi.setContentVisibility(kind, id, false, reason);
      onRemoved();
    } catch (error) {
      const status = error instanceof ApiError ? error.status : null;
      if (status === 401) navigate(`/login?next=${path}`, { replace: true });
      // A moderator who has not entered the code of the second sign-in step.
      else if (status === 403) navigate(`/admin/mfa?next=${path}`);
      else setFailed(error instanceof ApiError && error.problem.code === "OPEN_REPORT" ? OPEN_REPORT : erase ? "삭제하지 못했습니다." : "숨기지 못했습니다.");
    } finally {
      setPending(false);
    }
  }

  return <>{failed ? <span role="alert">{failed}</span> : null}<button className={className} type="button" disabled={pending} onClick={() => void remove(false)}>{pending ? "처리 중..." : "숨기기"}</button><button className={className} type="button" disabled={pending} onClick={() => void remove(true)}>삭제</button></>;
}
