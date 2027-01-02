import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { adminModerationApi } from "../api/admin";
import { ApiError, type ContentKind } from "../api/client";
import { useAuth } from "../auth/AuthContext";
import { askHideReason } from "../utils/hideReason";

/** Lets a moderator hide a post from everyone; it can be made public again from the hidden posts page. */
export default function ModeratorRemoveButton({ kind, id, path, className, onRemoved }: { kind: ContentKind; id: string; path: string; className: string; onRemoved: () => void }) {
  const navigate = useNavigate();
  const { member } = useAuth();
  const [pending, setPending] = useState(false);
  const [failed, setFailed] = useState(false);
  if (member?.role !== "MODERATOR") return null;

  async function remove() {
    const reason = pending ? null : askHideReason("글을");
    if (!reason) return;
    setPending(true);
    setFailed(false);
    try {
      await adminModerationApi.setContentVisibility(kind, id, false, reason);
      onRemoved();
    } catch (error) {
      const status = error instanceof ApiError ? error.status : null;
      if (status === 401) navigate(`/login?next=${path}`, { replace: true });
      // A moderator who has not entered the code of the second sign-in step.
      else if (status === 403) navigate(`/admin/mfa?next=${path}`);
      else setFailed(true);
    } finally {
      setPending(false);
    }
  }

  return <>{failed ? <span role="alert">숨기지 못했습니다.</span> : null}<button className={className} type="button" disabled={pending} onClick={() => void remove()}>{pending ? "처리 중..." : "숨기기"}</button></>;
}
